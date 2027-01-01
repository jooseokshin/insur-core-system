package com.insur.channel.mobile;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 앱 토큰 설정 (app.mobile.token.*)
 *
 * @param secret     액세스 토큰 서명 키 (HS256, MOBILE_TOKEN_SECRET, 32바이트 이상). 없으면 기동하지 않는다
 * @param issuer     토큰 발급자 (iss). 이 값이 아닌 토큰은 받지 않는다
 * @param accessTtl  액세스 토큰 수명 (기본 10분). 로그아웃해도 이 시간까지는 쓸 수 있으므로 짧게 둔다
 * @param refreshTtl 리프레시 토큰 하나의 수명 (기본 14일, 쓸 때마다 새로 받는다)
 * @param familyTtl  로그인 한 번의 최대 유지 기간 (기본 90일, 회전해도 늘지 않는다)
 */
@ConfigurationProperties(prefix = "app.mobile.token")
public record MobileTokenProperties(String secret, String issuer, Duration accessTtl, Duration refreshTtl, Duration familyTtl) {

    public MobileTokenProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.mobile.token.secret (MOBILE_TOKEN_SECRET) 는 32바이트 이상이어야 합니다.");
        }
        issuer = issuer == null || issuer.isBlank() ? "insur-mobile" : issuer;
        accessTtl = accessTtl == null ? Duration.ofMinutes(10) : accessTtl;
        refreshTtl = refreshTtl == null ? Duration.ofDays(14) : refreshTtl;
        familyTtl = familyTtl == null ? Duration.ofDays(90) : familyTtl;
    }
}
