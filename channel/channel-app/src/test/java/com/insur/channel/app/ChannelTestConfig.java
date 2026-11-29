package com.insur.channel.app;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 기간계 대신 {@link FakeCoreApi} 를 쓴다 */
@TestConfiguration
class ChannelTestConfig {

    @Bean
    @Primary
    FakeCoreApi fakeCoreApi() {
        return new FakeCoreApi();
    }
}
