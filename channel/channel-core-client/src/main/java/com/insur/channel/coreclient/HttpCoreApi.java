package com.insur.channel.coreclient;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * 기간계 API 의 HTTP 구현. 기간계 공통 전문({"header": {...}, "body": {...}})으로 주고받는다.
 * <ul>
 *     <li>토큰: 인증 서버에서 채널 클라이언트 자격(client credentials)으로 받아 만료 30초 전까지 다시 쓴다.</li>
 *     <li>오류: 기간계 응답코드가 0000 이 아니면 그 코드와 문장으로 {@link CoreApiException}. 연결 실패·5xx 는 E-CHN-503.</li>
 *     <li>토큰이 거절되면(401) 토큰을 버리고 한 번만 다시 받는다 (인증 서버 재기동으로 키가 바뀐 경우).</li>
 * </ul>
 */
@Slf4j
public class HttpCoreApi implements CoreApi {

    private static final ParameterizedTypeReference<Map<String, Object>> TOKEN = new ParameterizedTypeReference<>() {
    };

    private final CoreClientProperties props;
    private final RestClient core;
    private final RestClient auth;
    private String accessToken;
    private Instant tokenExpiresAt = Instant.EPOCH;

    public HttpCoreApi(CoreClientProperties props, RestClient.Builder builder) {
        this.props = props;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.timeout());
        factory.setReadTimeout(props.timeout());
        this.core = builder.clone().baseUrl(props.baseUrl()).requestFactory(factory).build();
        this.auth = builder.clone().requestFactory(factory).build();
    }

    // ---- 전문 모양 ----

    record Header(String globalTxId, String responseCode, String responseMsg) {
    }

    record Envelope<T>(Header header, T body) {
    }

    record ProductList(List<Product> items) {
    }

    @Override
    public List<Product> products(String insrClsCd, boolean onSaleOnly) {
        Map<String, Object> body = new HashMap<>();
        body.put("insrClsCd", insrClsCd);
        body.put("onSaleOnly", onSaleOnly);
        ProductList list = post("/api/product/list", null, body, new ParameterizedTypeReference<Envelope<ProductList>>() {
        });
        return list == null || list.items() == null ? List.of() : list.items();
    }

    @Override
    public Quote quote(QuoteRequest request) {
        return post("/api/premium/quote", null, request, new ParameterizedTypeReference<Envelope<Quote>>() {
        });
    }

    @Override
    public Applied apply(String globalTxId, ApplyRequest request) {
        return post("/api/contract/apply", globalTxId, request, new ParameterizedTypeReference<Envelope<Applied>>() {
        });
    }

    @Override
    public Contract contract(String contractNo) {
        return post("/api/contract/inquiry", null, Map.of("contractNo", contractNo), new ParameterizedTypeReference<Envelope<Contract>>() {
        });
    }

    @Override
    public VirtualAccount issueVirtualAccount(String contractNo) {
        return post("/api/contract/vacct/issue", null, Map.of("contractNo", contractNo),
                new ParameterizedTypeReference<Envelope<VirtualAccount>>() {
                });
    }

    @Override
    public VirtualAccount virtualAccount(String contractNo) {
        return post("/api/contract/vacct/inquiry", null, Map.of("contractNo", contractNo),
                new ParameterizedTypeReference<Envelope<VirtualAccount>>() {
                });
    }

    private <T> T post(String path, String globalTxId, Object body, ParameterizedTypeReference<Envelope<T>> type) {
        String txId = globalTxId != null ? globalTxId : "CHQ-" + UUID.randomUUID();
        Map<String, Object> message = new HashMap<>();
        message.put("header", Map.of("globalTxId", txId));
        message.put("body", body);
        try {
            return send(path, message, type, true);
        } catch (ResourceAccessException e) {
            log.warn("기간계 연결 실패: {} {}", path, e.getMessage());
            throw CoreApiException.unavailable(null);
        }
    }

    private <T> T send(String path, Map<String, Object> message, ParameterizedTypeReference<Envelope<T>> type, boolean retryOn401) {
        return core.post().uri(path)
                .header("Authorization", "Bearer " + token())
                .contentType(MediaType.APPLICATION_JSON)
                .body(message)
                .exchange((request, response) -> {
                    HttpStatusCode status = response.getStatusCode();
                    if (status.value() == 401 && retryOn401) {
                        clearToken();
                        return send(path, message, type, false);
                    }
                    if (status.value() == 401 || status.value() == 403) {
                        log.error("기간계가 채널 토큰을 거절했습니다: {} {}", path, status);
                        throw CoreApiException.unavailable("채널 인증 오류");
                    }
                    if (status.is5xxServerError() && status.value() != 503) {
                        throw CoreApiException.unavailable(null);
                    }
                    Envelope<T> envelope = response.bodyTo(type);
                    if (envelope == null || envelope.header() == null) {
                        throw CoreApiException.unavailable("응답 형식 오류");
                    }
                    String code = envelope.header().responseCode();
                    if (!"0000".equals(code)) {
                        HttpStatus mapped = HttpStatus.resolve(status.value());
                        throw new CoreApiException(mapped == null || mapped.is2xxSuccessful() ? HttpStatus.BAD_REQUEST : mapped,
                                code, envelope.header().responseMsg());
                    }
                    return envelope.body();
                });
    }

    /** 채널 시스템 토큰 (만료 30초 전까지 다시 쓴다) */
    synchronized String token() {
        if (accessToken != null && Instant.now().isBefore(tokenExpiresAt.minusSeconds(30))) {
            return accessToken;
        }
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("scope", "channel");
        Map<String, Object> res;
        try {
            res = auth.post().uri(props.tokenUrl())
                    .headers(h -> h.setBasicAuth(props.clientId(), props.clientSecret()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .exchange((request, response) -> {
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            log.error("채널 토큰 발급 실패: {}", response.getStatusCode());
                            throw CoreApiException.unavailable("채널 인증 오류");
                        }
                        return response.bodyTo(TOKEN);
                    });
        } catch (ResourceAccessException e) {
            log.warn("인증 서버 연결 실패: {}", e.getMessage());
            throw CoreApiException.unavailable(null);
        }
        if (res == null || res.get("access_token") == null) {
            throw CoreApiException.unavailable("채널 인증 오류");
        }
        accessToken = (String) res.get("access_token");
        long expiresIn = res.get("expires_in") instanceof Number n ? n.longValue() : 300;
        tokenExpiresAt = Instant.now().plusSeconds(expiresIn);
        return accessToken;
    }

    private synchronized void clearToken() {
        accessToken = null;
        tokenExpiresAt = Instant.EPOCH;
    }
}
