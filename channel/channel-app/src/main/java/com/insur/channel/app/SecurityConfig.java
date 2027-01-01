package com.insur.channel.app;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * 채널계 보안.
 * <ul>
 *     <li>/admin/** : 채널 운영자(HTTP Basic, 계정 channel-admin, 비밀번호 CHANNEL_ADMIN_PASSWORD). 비밀번호가 없으면 모두 막는다</li>
 *     <li>/mcp : 로그인 없음 (공개 읽기 전용 도구). 긴급 정지·호출 제한은 McpHttpFilter</li>
 *     <li>고객 API : 세션 로그인(쿠키 INSUR_CHANNEL_SESSION). 상태를 바꾸는 요청은 CSRF 토큰(쿠키 XSRF-TOKEN → 헤더 X-XSRF-TOKEN)이 필요하다</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    public static final String ROLE_CUSTOMER = "CUSTOMER";

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    @Order(1)
    SecurityFilterChain adminChain(HttpSecurity http, @Value("${app.admin.password:}") String adminPassword) throws Exception {
        http.securityMatcher("/admin/**")
                .csrf(c -> c.disable())   // 브라우저가 아니라 운영 도구(curl 등)가 Basic 으로 부른다
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(b -> {
                })
                .userDetailsService(new InMemoryUserDetailsManager(adminPassword.isBlank() ? new org.springframework.security.core.userdetails.UserDetails[0]
                        : new org.springframework.security.core.userdetails.UserDetails[]{User.withUsername("channel-admin")
                        .password(PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(adminPassword))
                        .roles("CHANNEL_ADMIN").build()}))
                .authorizeHttpRequests(a -> {
                    if (adminPassword.isBlank()) {
                        a.anyRequest().denyAll();
                    } else {
                        a.anyRequest().hasRole("CHANNEL_ADMIN");
                    }
                });
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain mcpChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/mcp", "/mcp/**")
                .csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain customerChain(HttpSecurity http, SecurityContextRepository repo) throws Exception {
        http.csrf(c -> c.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse()).spa())
                .securityContext(s -> s.securityContextRepository(repo))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .formLogin(f -> f.disable())
                .httpBasic(b -> b.disable())
                .logout(l -> l.disable())
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/api/products", "/api/products/*", "/api/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/quote", "/api/idv/request", "/api/idv/confirm",
                                "/api/customers/signup", "/api/auth/login").permitAll()
                        .requestMatchers("/api/me", "/api/auth/logout", "/api/applications", "/api/my/**").hasRole(ROLE_CUSTOMER)
                        .requestMatchers("/error", "/actuator/health").permitAll()
                        .anyRequest().denyAll());
        return http.build();
    }
}
