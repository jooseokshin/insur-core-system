package com.insur.channel.mcp.mobile;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MCP 가 부르는 모바일 서버 (app.mcp.mobile.*)
 *
 * @param baseUrl 모바일 서버 주소 (MOBILE_BASE_URL, 기본 http://127.0.0.1:8083)
 * @param timeout 연결·응답 시간 한도 (기본 10초)
 */
@ConfigurationProperties(prefix = "app.mcp.mobile")
public record MobileClientProperties(String baseUrl, Duration timeout) {

    public MobileClientProperties {
        baseUrl = baseUrl == null || baseUrl.isBlank() ? "http://127.0.0.1:8083" : baseUrl.replaceAll("/+$", "");
        timeout = timeout == null ? Duration.ofSeconds(10) : timeout;
    }
}
