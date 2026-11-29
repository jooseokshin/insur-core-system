package com.insur.channel.coreclient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

/**
 * 기간계 HTTP 연계: 토큰 재사용, 401 이면 토큰을 다시 받아 한 번 재시도, 기간계 응답코드 전달, 장애는 E-CHN-503.
 * 프로세스 안 HTTP 서버로 인증 서버와 기간계를 흉내 낸다.
 */
class HttpCoreApiTest {

    HttpServer server;
    HttpCoreApi api;
    final AtomicInteger tokenCalls = new AtomicInteger();
    final List<String> authHeaders = new CopyOnWriteArrayList<>();
    final List<String> bodies = new CopyOnWriteArrayList<>();
    volatile int rejectNext;            // 다음 기간계 호출 몇 번을 401 로
    volatile String coreAnswer;         // 기간계 응답 본문
    volatile int coreStatus = 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", ex -> {
            int n = tokenCalls.incrementAndGet();
            write(ex, 200, "{\"access_token\":\"tok-" + n + "\",\"token_type\":\"Bearer\",\"expires_in\":600}");
        });
        server.createContext("/api/", ex -> {
            authHeaders.add(ex.getRequestHeaders().getFirst("Authorization"));
            bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (rejectNext > 0) {
                rejectNext--;
                write(ex, 401, "");
                return;
            }
            write(ex, coreStatus, coreAnswer);
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        api = new HttpCoreApi(new CoreClientProperties(base, base + "/token", "ch-direct", "secret", Duration.ofSeconds(3)), RestClient.builder());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    static void write(HttpExchange ex, int status, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length == 0 ? -1 : b.length);
        if (b.length > 0) {
            ex.getResponseBody().write(b);
        }
        ex.close();
    }

    static String ok(String body) {
        return "{\"header\":{\"globalTxId\":\"x\",\"responseCode\":\"0000\",\"responseMsg\":\"정상\"},\"body\":" + body + "}";
    }

    @Test
    void 토큰을_다시_쓰고_전문으로_감싸_보낸다() {
        coreAnswer = ok("{\"contractNo\":\"POL-1\",\"applNo\":\"APP-1\",\"ctrStatCd\":\"10\",\"totalPremium\":1000}");
        api.contract("POL-1");
        CoreApi.Contract c = api.contract("POL-1");
        assertThat(c.contractNo()).isEqualTo("POL-1");
        assertThat(tokenCalls).hasValue(1);
        assertThat(authHeaders).containsOnly("Bearer tok-1");
        assertThat(bodies.get(0)).contains("\"header\"").contains("\"globalTxId\":\"CHQ-").contains("\"contractNo\":\"POL-1\"");
    }

    @Test
    void 청약은_받은_거래_ID_를_그대로_쓴다() {
        coreAnswer = ok("{\"contractNo\":\"POL-1\",\"applNo\":\"APP-1\",\"ctrStatCd\":\"10\",\"totalPremium\":1000}");
        api.apply("CH-abc", new CoreApi.ApplyRequest("04", "TRV", null, null, "C1", "C1", null, null, null, List.of()));
        assertThat(bodies.get(0)).contains("\"globalTxId\":\"CH-abc\"");
    }

    @Test
    void 토큰이_거절되면_새_토큰으로_한번만_다시_보낸다() {
        coreAnswer = ok("{\"contractNo\":\"POL-1\"}");
        rejectNext = 1;
        assertThat(api.contract("POL-1").contractNo()).isEqualTo("POL-1");
        assertThat(authHeaders).containsExactly("Bearer tok-1", "Bearer tok-2");

        rejectNext = 2;
        assertThatThrownBy(() -> api.contract("POL-1")).isInstanceOfSatisfying(CoreApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("E-CHN-503"));
    }

    @Test
    void 기간계_응답코드는_그대로_전하고_장애는_503() {
        coreStatus = 400;
        coreAnswer = "{\"header\":{\"globalTxId\":\"x\",\"responseCode\":\"E-PRM-005\",\"responseMsg\":\"필수 요율 계수 없음\"},\"body\":null}";
        assertThatThrownBy(() -> api.quote(new CoreApi.QuoteRequest("01", null, null, null, null, List.of())))
                .isInstanceOfSatisfying(CoreApiException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("E-PRM-005");
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getMessage()).isEqualTo("필수 요율 계수 없음");
                });

        coreStatus = 500;
        coreAnswer = "oops";
        assertThatThrownBy(() -> api.contract("POL-1")).isInstanceOfSatisfying(CoreApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        server.stop(0);
        assertThatThrownBy(() -> api.contract("POL-1")).isInstanceOfSatisfying(CoreApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("E-CHN-503"));
    }
}
