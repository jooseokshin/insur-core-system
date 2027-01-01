package com.insur.channel.mcp.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.insur.channel.common.ChannelException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

/**
 * MCP → 모바일 서버 HTTP 연계: 응답 읽기, 모바일 서버 오류 코드 전달, 5xx·연결 실패는 503 E-MCP-004.
 * 응답 JSON 은 모바일 서버(ProductController) 모양에서 MCP 가 쓰지 않는 칸까지 넣어, 모르는 칸을 무시하는지도 본다.
 */
class HttpMobileApiTest {

    HttpServer server;
    final AtomicReference<String> lastBody = new AtomicReference<>();
    final AtomicReference<String> lastAgent = new AtomicReference<>();
    volatile int status = 200;
    volatile String response = "";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            lastAgent.set(ex.getRequestHeaders().getFirst("User-Agent"));
            byte[] b = response.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, b.length == 0 ? -1 : b.length);
            if (b.length > 0) {
                ex.getResponseBody().write(b);
            }
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    HttpMobileApi api() {
        return new HttpMobileApi(new MobileClientProperties("http://127.0.0.1:" + server.getAddress().getPort() + "/", Duration.ofSeconds(2)),
                RestClient.builder());
    }

    static final String PRODUCT_BODY = """
            {"prdCd":"TRV-T","prdNm":"시험 여행","insrClsCd":"04","prdDesc":"d","saleFrom":"2026-01-01","saleTo":null,
             "minTermDays":1,"maxTermDays":90,"onSale":true,"coverages":[{"cvrgCd":"TR001","cvrgNm":"해외상해의료비","cvrgType":"MAIN",
             "required":true,"minIsrdAmt":10000000,"maxIsrdAmt":100000000,"deductibleAmt":0}]}""";

    static final String PRODUCT = """
            {"product":%s,"className":"해외여행","ratingFields":[{"key":"insuredAge","label":"피보험자 만 나이","type":"number",
             "options":[],"min":19,"max":79,"derivedFromBirth":true}],"creditInfoConsentRequired":false}""".formatted(PRODUCT_BODY);

    @Test
    void 상품과_견적을_읽고_모르는_칸은_무시한다() {
        response = "[" + PRODUCT + "]";
        List<MobileApi.ProductView> list = api().products();
        assertThat(list).singleElement().satisfies(v -> {
            assertThat(v.product().prdCd()).isEqualTo("TRV-T");
            assertThat(v.product().coverages().get(0).minIsrdAmt()).isEqualByComparingTo("10000000");
            assertThat(v.ratingFields().get(0).derivedFromBirth()).isTrue();
        });
        assertThat(lastAgent.get()).isEqualTo(HttpMobileApi.USER_AGENT);

        response = """
                {"product":%s,"request":{"insrClsCd":"04","prdCd":"TRV-T","startDate":"2026-12-03","endDate":"2026-12-10","rating":null,
                 "coverages":[]},"quote":{"insrClsCd":"04","days":7,"requiredFactors":[],"combinedFactor":1,
                 "coverages":[{"cvrgCd":"TR001","cvrgNm":"해외상해의료비","isrdAmt":10000000,"annualRate":0.001,"prem":192}],"totalPremium":192}}"""
                .formatted(PRODUCT_BODY);
        MobileApi.QuoteResult r = api().quote(new MobileApi.QuoteInput("TRV-T", null, null,
                new MobileApi.Rating(null, null, null, "ASIA", 33), List.of(new MobileApi.CoverageAmount("TR001", new BigDecimal("10000000")))));
        assertThat(r.request().endDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(r.quote().totalPremium()).isEqualByComparingTo("192");
        assertThat(lastBody.get()).contains("\"travelRegion\":\"ASIA\"").contains("\"insuredAge\":33");
    }

    @Test
    void 모바일_서버의_업무_오류는_코드와_상태를_그대로_전한다() {
        status = 404;
        response = "{\"code\":\"E-QTE-001\",\"message\":\"판매 중인 상품이 아닙니다.\"}";
        assertThatThrownBy(() -> api().product("NOPE")).isInstanceOfSatisfying(ChannelException.class, e -> {
            assertThat(e.getCode()).isEqualTo("E-QTE-001");
            assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(e.getMessage()).isEqualTo("판매 중인 상품이 아닙니다.");
        });
    }

    @Test
    void 모바일_서버_5xx_와_연결_실패는_503_E_MCP_004() {
        status = 500;
        response = "{\"code\":\"E-CHN-500\",\"message\":\"x\"}";
        assertThatThrownBy(() -> api().products()).isInstanceOfSatisfying(ChannelException.class, e -> {
            assertThat(e.getCode()).isEqualTo("E-MCP-004");
            assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        });
        HttpMobileApi api = api();
        server.stop(0);
        assertThatThrownBy(api::products).isInstanceOfSatisfying(ChannelException.class, e -> assertThat(e.getCode()).isEqualTo("E-MCP-004"));
    }
}
