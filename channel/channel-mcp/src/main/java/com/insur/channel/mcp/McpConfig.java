package com.insur.channel.mcp;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration
@EnableConfigurationProperties(McpProperties.class)
public class McpConfig {

    /** 보안 필터보다 앞에서 막는다 (정지 중에는 아무것도 하지 않게) */
    @Bean
    FilterRegistrationBean<McpHttpFilter> mcpHttpFilter(McpGuard guard, McpProperties props) {
        FilterRegistrationBean<McpHttpFilter> reg = new FilterRegistrationBean<>(new McpHttpFilter(guard, props));
        reg.addUrlPatterns("/mcp", "/mcp/*");
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return reg;
    }
}
