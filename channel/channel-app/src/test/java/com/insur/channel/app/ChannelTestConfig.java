package com.insur.channel.app;

import com.insur.channel.coreclient.FakeCoreApi;
import com.insur.channel.product.ProductController;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.json.JsonMapper;

/** 기간계 대신 {@link FakeCoreApi}, 모바일 서버 대신 {@link InProcessMobileApi} 를 쓴다 */
@TestConfiguration
class ChannelTestConfig {

    @Bean
    @Primary
    FakeCoreApi fakeCoreApi() {
        return new FakeCoreApi();
    }

    @Bean
    @Primary
    InProcessMobileApi inProcessMobileApi(ProductController controller, JsonMapper json) {
        return new InProcessMobileApi(controller, json);
    }
}
