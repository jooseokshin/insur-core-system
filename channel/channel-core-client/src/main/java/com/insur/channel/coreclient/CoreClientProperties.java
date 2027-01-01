package com.insur.channel.coreclient;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 기간계 연계 설정 (app.core.*)
 *
 * @param baseUrl      기간계 주소 (예: http://core:8080)
 * @param tokenUrl     인증 서버 토큰 주소 (예: http://auth:8081/auth/oauth2/token)
 * @param clientId     채널 클라이언트 ID (인증 서버 app.oauth.channels 에 등록한 값, 다이렉트 = ch-direct)
 * @param clientSecret 채널 클라이언트 비밀값 (CHANNEL_CLIENT_SECRET)
 * @param timeout      기간계 호출 응답 대기 시간
 */
@ConfigurationProperties(prefix = "app.core")
public record CoreClientProperties(String baseUrl, String tokenUrl, String clientId, String clientSecret, Duration timeout) {

    public CoreClientProperties {
        timeout = timeout == null ? Duration.ofSeconds(10) : timeout;
    }
}
