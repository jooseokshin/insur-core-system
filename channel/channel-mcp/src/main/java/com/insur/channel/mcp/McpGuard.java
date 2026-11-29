package com.insur.channel.mcp;

import com.insur.channel.common.ChannelException;
import com.insur.channel.mcp.mapper.McpMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * MCP 긴급 정지와 감사 기록.
 * <ul>
 *     <li>정지: 배포 스위치(MCP_ENABLED)와 DB 스위치(TB_CHN_SWITCH 'MCP') 둘 다 켜져 있어야 연다.
 *     DB 스위치는 재배포 없이 운영자가 바로 끈다 (/admin/mcp/switch). 5초 동안 기억해 두므로 끈 뒤 5초 안에 모두 멈춘다</li>
 *     <li>감사: 도구 호출마다 도구 이름, 인자 요약(개인정보를 받지 않는 도구만 있으므로 값 그대로, 500자까지),
 *     결과, 오류 코드, 걸린 시간, 가린 IP 를 남긴다</li>
 * </ul>
 */
@Slf4j
@Service
public class McpGuard {

    public static final String SWITCH_CD = "MCP";
    static final Duration SWITCH_CACHE = Duration.ofSeconds(5);

    private final McpMapper mapper;
    private final McpProperties props;
    private final Clock clock;
    private volatile Boolean cachedOn;
    private volatile Instant cachedAt = Instant.EPOCH;

    public McpGuard(McpMapper mapper, McpProperties props, Clock clock) {
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    /** MCP 를 열어도 되는지 */
    public boolean isOpen() {
        if (!props.enabled()) {
            return false;
        }
        Instant now = clock.instant();
        Boolean on = cachedOn;
        if (on == null || now.isAfter(cachedAt.plus(SWITCH_CACHE))) {
            on = mapper.findSwitch(SWITCH_CD).map(McpMapper.Switch::enabledYn).orElse(false);
            cachedOn = on;
            cachedAt = now;
        }
        return on;
    }

    /** 스위치를 바꾼다 (기억해 둔 값도 바로 바꾼다) */
    public McpMapper.Switch setSwitch(boolean enabled, String reason, String by) {
        mapper.updateSwitch(SWITCH_CD, enabled, reason, LocalDateTime.now(clock), by);
        cachedOn = enabled;
        cachedAt = clock.instant();
        log.warn("MCP 스위치 변경: enabled={} by={} reason={}", enabled, by, reason);
        return mapper.findSwitch(SWITCH_CD).orElseThrow();
    }

    public McpMapper.Switch currentSwitch() {
        return mapper.findSwitch(SWITCH_CD).orElseThrow();
    }

    /**
     * 도구 하나를 실행하고 기록한다. 정지 중이면 실행하지 않고 E-MCP-001 을 던진다.
     */
    public <T> T call(String tool, String argsSummary, Supplier<T> body) {
        long t0 = System.nanoTime();
        String addr = maskedClientAddr();
        if (!isOpen()) {
            write(tool, argsSummary, "BLOCKED", "E-MCP-001", t0, addr);
            throw new ChannelException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "E-MCP-001",
                    "지금은 AI 도구 서비스를 잠시 멈췄습니다. 홈페이지에서 이용해 주세요.");
        }
        try {
            T result = body.get();
            write(tool, argsSummary, "OK", null, t0, addr);
            return result;
        } catch (ChannelException e) {
            write(tool, argsSummary, "ERROR", e.getCode(), t0, addr);
            throw e;
        } catch (RuntimeException e) {
            write(tool, argsSummary, "ERROR", "E-MCP-999", t0, addr);
            throw e;
        }
    }

    private void write(String tool, String args, String result, String errorCd, long t0, String addr) {
        try {
            String a = args == null ? null : (args.length() > 500 ? args.substring(0, 500) : args);
            mapper.insertCallLog(new McpMapper.CallLog(null, tool, a, result, errorCd,
                    (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - t0) / 1_000_000), addr, LocalDateTime.now(clock)));
        } catch (RuntimeException e) {
            log.error("MCP 호출 기록 실패: {}", tool, e);   // 기록 실패로 도구 응답을 막지 않는다
        }
    }

    static String maskedClientAddr() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes s) {
            return mask(s.getRequest().getRemoteAddr());
        }
        return null;
    }

    /** IPv4 는 끝자리, IPv6 는 앞 네 묶음만 남긴다 */
    static String mask(String ip) {
        if (ip == null) {
            return null;
        }
        if (ip.contains(".") && !ip.contains(":")) {
            int i = ip.lastIndexOf('.');
            return ip.substring(0, i) + ".*";
        }
        String[] parts = ip.split(":");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(4, parts.length); i++) {
            sb.append(parts[i]).append(':');
        }
        return sb.append('*').toString();
    }
}
