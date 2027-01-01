package com.insur.channel.mobile;

import com.insur.channel.coreclient.FakeCoreApi;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 기간계 대신 {@link FakeCoreApi} (웹 앱 시험과 같은 가짜, channel-core-client testFixtures) */
@TestConfiguration
class MobileTestConfig {

    @Bean
    @Primary
    FakeCoreApi fakeCoreApi() {
        return new FakeCoreApi();
    }
}
