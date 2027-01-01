package com.insur.channel.mobile;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 모바일 앱 보안. 세션과 쿠키를 쓰지 않고 요청마다 {@code Authorization: Bearer <액세스 토큰>} 을 본다.
 * 쿠키로 인증하지 않으므로 CSRF 토큰도 쓰지 않는다 (브라우저가 저절로 붙이는 자격 증명이 없다).
 * <ul>
 *     <li>로그인 없이: 상품·견적(MCP 도 이것을 부른다), 본인인증·가입, 토큰 발급·갱신·로그아웃</li>
 *     <li>로그인한 고객(ROLE_CUSTOMER): /api/me, 청약, 내 계약</li>
 * </ul>
 * 토큰이 없거나 맞지 않으면 401 과 {"code":"E-MOB-001"} 로 답한다. 앱은 리프레시 토큰으로 새 액세스 토큰을 받아 다시 보낸다.
 */
@Configuration
@EnableConfigurationProperties(MobileTokenProperties.class)
public class MobileSecurityConfig {

    public static final String ROLE_CUSTOMER = "CUSTOMER";

    @Bean
    SecretKey mobileTokenKey(MobileTokenProperties props) {
        return new SecretKeySpec(props.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    JwtEncoder mobileJwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    /** HS256 만, 발급자 일치, 만료 확인, token_use = access 인 것만 받는다 */
    @Bean
    JwtDecoder mobileJwtDecoder(SecretKey key, MobileTokenProperties props) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> accessOnly = jwt -> MobileTokenService.ACCESS.equals(jwt.getClaimAsString(MobileTokenService.TOKEN_USE))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "액세스 토큰이 아닙니다", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(props.issuer()), accessOnly));
        return decoder;
    }

    @Bean
    SecurityFilterChain mobileChain(HttpSecurity http) throws Exception {
        AuthenticationEntryPoint unauthorized = (request, response, e) -> {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setHeader("WWW-Authenticate", "Bearer");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"code\":\"E-MOB-001\",\"message\":\"로그인이 필요합니다.\"}");
        };
        http.csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(f -> f.disable())
                .httpBasic(b -> b.disable())
                .logout(l -> l.disable())
                .requestCache(r -> r.disable())
                .exceptionHandling(e -> e.authenticationEntryPoint(unauthorized))
                .oauth2ResourceServer(o -> o
                        .authenticationEntryPoint(unauthorized)
                        .jwt(j -> j.jwtAuthenticationConverter(MobileSecurityConfig::customer)))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/api/products", "/api/products/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/quote", "/api/idv/request", "/api/idv/confirm", "/api/customers/signup",
                                "/api/auth/token", "/api/auth/refresh", "/api/auth/logout").permitAll()
                        .requestMatchers("/api/me", "/api/applications", "/api/my/**").hasRole(ROLE_CUSTOMER)
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll());
        return http.build();
    }

    /** 토큰의 sub(고객번호)가 Principal 이름이 된다 (청약·내 계약 컨트롤러는 웹과 같은 코드) */
    static AbstractAuthenticationToken customer(Jwt jwt) {
        return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + ROLE_CUSTOMER)), jwt.getSubject());
    }
}
