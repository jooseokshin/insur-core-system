package com.insur.channel.mcp.mobile;

import com.insur.channel.common.ChannelException;
import com.insur.channel.common.ErrorBody;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 모바일 서버 HTTP 연계. 모바일 서버의 오류 코드(E-QTE-001 등)와 4xx 상태는 그대로 전하고,
 * 연결 실패·시간 초과·5xx 는 503 E-MCP-004 로 바꾼다 (모바일 서버가 멈추면 MCP 도구도 쓸 수 없다).
 */
@Slf4j
public class HttpMobileApi implements MobileApi {

    static final String USER_AGENT = "insur-channel-mcp/1.0";

    private final RestClient http;

    public HttpMobileApi(MobileClientProperties props, RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.timeout());
        factory.setReadTimeout(props.timeout());
        this.http = builder.clone().baseUrl(props.baseUrl()).requestFactory(factory)
                .defaultHeader("User-Agent", USER_AGENT).build();
    }

    @Override
    public List<ProductView> products() {
        return call("/api/products", () -> http.get().uri("/api/products").accept(MediaType.APPLICATION_JSON)
                .exchange((req, res) -> read(res, new ParameterizedTypeReference<List<ProductView>>() {
                })));
    }

    @Override
    public ProductView product(String prdCd) {
        return call("/api/products/{prdCd}", () -> http.get().uri("/api/products/{prdCd}", prdCd).accept(MediaType.APPLICATION_JSON)
                .exchange((req, res) -> read(res, new ParameterizedTypeReference<ProductView>() {
                })));
    }

    @Override
    public QuoteResult quote(QuoteInput input) {
        return call("/api/quote", () -> http.post().uri("/api/quote").contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON).body(input)
                .exchange((req, res) -> read(res, new ParameterizedTypeReference<QuoteResult>() {
                })));
    }

    /** 2xx 면 본문, 4xx 면 모바일 서버의 {code, message} 를 그대로 예외로, 그 밖은 503 */
    private static <T> T read(RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse res, ParameterizedTypeReference<T> type)
            throws java.io.IOException {
        int status = res.getStatusCode().value();
        if (status >= 200 && status < 300) {
            T body = res.bodyTo(type);
            if (body == null) {
                throw unavailable();
            }
            return body;
        }
        if (status >= 400 && status < 500) {
            ErrorBody err = null;
            try {
                err = res.bodyTo(ErrorBody.class);
            } catch (RuntimeException ignored) {
                // 오류 본문이 없거나 형식이 다르면 아래 기본 문장
            }
            HttpStatus mapped = HttpStatus.resolve(status);
            throw new ChannelException(mapped == null ? HttpStatus.BAD_REQUEST : mapped,
                    err == null || err.code() == null ? "E-MCP-004" : err.code(),
                    err == null || err.message() == null ? "상품 안내 서버가 요청을 받지 않았습니다." : err.message());
        }
        log.warn("모바일 서버 오류 응답: {}", status);
        throw unavailable();
    }

    private static <T> T call(String path, java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (ResourceAccessException e) {
            log.warn("모바일 서버 연결 실패: {} {}", path, e.getMessage());
            throw unavailable();
        } catch (RestClientException e) {
            log.warn("모바일 서버 응답을 읽지 못했습니다: {} {}", path, e.getMessage());
            throw unavailable();
        }
    }

    static ChannelException unavailable() {
        return new ChannelException(HttpStatus.SERVICE_UNAVAILABLE, "E-MCP-004", "상품 안내 서버에 연결하지 못했습니다. 잠시 뒤에 다시 해 주세요.");
    }
}
