package com.insur.channel.mcp;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * /mcp 앞단: 긴급 정지면 503, IP 별 호출 제한(토큰 버킷)을 넘으면 429 (Retry-After).
 * 로그인이 없는 공개 도구라 사용자 대신 IP 로 센다. 역방향 프록시 뒤에서는 프록시가 넘긴 주소를 쓰도록
 * server.forward-headers-strategy 를 맞춰야 한다 (그러지 않으면 모든 호출이 프록시 IP 하나로 묶인다).
 * 서버 메모리에 세므로 서버가 N대면 N배를 허용한다.
 */
public class McpHttpFilter extends OncePerRequestFilter {

    private static final int MAX_BUCKETS = 100_000;

    private final McpGuard guard;
    private final McpProperties props;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public McpHttpFilter(McpGuard guard, McpProperties props) {
        this.guard = guard;
        this.props = props;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !(uri.equals("/mcp") || uri.startsWith("/mcp/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (!guard.isOpen()) {
            write(res, 503, null, "E-MCP-001", "지금은 AI 도구 서비스를 잠시 멈췄습니다.");
            return;
        }
        if (buckets.size() > MAX_BUCKETS) {
            buckets.clear();   // 주소가 너무 많이 쌓이면 비운다 (메모리 보호)
        }
        Bucket b = buckets.computeIfAbsent(req.getRemoteAddr(), k -> new Bucket(props.rateCapacity()));
        long wait = b.take(props.rateCapacity(), props.ratePerMinute());
        if (wait > 0) {
            write(res, 429, wait, "E-MCP-003", "호출이 너무 많습니다. 잠시 뒤에 다시 해 주세요.");
            return;
        }
        chain.doFilter(req, res);
    }

    private static void write(HttpServletResponse res, int status, Long retryAfter, String code, String msg) throws IOException {
        res.setStatus(status);
        if (retryAfter != null) {
            res.setHeader("Retry-After", String.valueOf(retryAfter));
        }
        res.setContentType("application/json");
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        res.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + msg + "\"}");
    }

    /** 토큰 버킷 (정수 계산: 토큰 1개 = 1,000,000 단위) */
    static final class Bucket {
        private static final long UNIT = 1_000_000L;
        private long tokens;
        private long last = System.nanoTime();

        Bucket(int capacity) {
            this.tokens = capacity * UNIT;
        }

        /** 하나를 쓴다. 쓸 수 있으면 0, 아니면 기다릴 초 */
        synchronized long take(int capacity, int perMinute) {
            long now = System.nanoTime();
            long refill = (now - last) * perMinute * UNIT / 60_000_000_000L;
            if (refill > 0) {
                tokens = Math.min(capacity * UNIT, tokens + refill);
                last = now;
            }
            if (tokens >= UNIT) {
                tokens -= UNIT;
                return 0;
            }
            long missing = UNIT - tokens;
            return Math.max(1, (missing * 60 + perMinute * UNIT - 1) / (perMinute * UNIT));
        }
    }
}
