package com.insur.channel.mcp;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MCP 설정 (app.mcp.*)
 *
 * @param enabled         배포 단위 스위치 (MCP_ENABLED). false 면 DB 스위치와 상관없이 /mcp 가 503 이다
 * @param webBaseUrl      가입 링크에 쓰는 고객 웹 주소 (CHANNEL_WEB_BASE_URL)
 * @param rateCapacity    IP 하나가 한 번에 몰아 보낼 수 있는 호출 수
 * @param ratePerMinute   IP 하나에 분당 다시 차는 호출 수
 */
@ConfigurationProperties(prefix = "app.mcp")
public record McpProperties(Boolean enabled, String webBaseUrl, Integer rateCapacity, Integer ratePerMinute) {

    public McpProperties {
        enabled = enabled == null || enabled;
        webBaseUrl = webBaseUrl == null || webBaseUrl.isBlank() ? "http://127.0.0.1:5174" : webBaseUrl.replaceAll("/+$", "");
        rateCapacity = rateCapacity == null ? 30 : rateCapacity;
        ratePerMinute = ratePerMinute == null ? 60 : ratePerMinute;
    }
}
