package com.insur.channel.coreclient;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * 기간계 연계 빈. 시험은 {@link CoreApi} 를 가짜로 바꿔 끼운다.
 */
@Configuration
@EnableConfigurationProperties(CoreClientProperties.class)
public class CoreClientConfig {

    @Bean
    @ConditionalOnMissingBean(CoreApi.class)
    CoreApi coreApi(CoreClientProperties props, RestClient.Builder builder) {
        return new HttpCoreApi(props, builder);
    }
}
