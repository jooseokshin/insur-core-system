package com.insur.channel.mcp;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import com.insur.channel.mcp.mobile.HttpMobileApi;
import com.insur.channel.mcp.mobile.MobileApi;
import com.insur.channel.mcp.mobile.MobileClientProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration
@EnableConfigurationProperties({McpProperties.class, MobileClientProperties.class})
public class McpConfig {

    /** 도구가 부르는 모바일 서버. 시험은 가짜로 바꾼다 */
    @Bean
    @ConditionalOnMissingBean(MobileApi.class)
    MobileApi mobileApi(MobileClientProperties props, RestClient.Builder builder) {
        return new HttpMobileApi(props, builder);
    }

    /** 보안 필터보다 앞에서 막는다 (정지 중에는 아무것도 하지 않게) */
    @Bean
    FilterRegistrationBean<McpHttpFilter> mcpHttpFilter(McpGuard guard, McpProperties props) {
        FilterRegistrationBean<McpHttpFilter> reg = new FilterRegistrationBean<>(new McpHttpFilter(guard, props));
        reg.addUrlPatterns("/mcp", "/mcp/*");
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return reg;
    }
}
