package com.insur.channel.policy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 청약 모듈 설정: 가입 경로는 실행 앱의 {@code app.channel.entry-path} (없으면 WEB) */
@Configuration
public class PolicyConfig {

    @Bean
    EntryPath entryPath(@Value("${app.channel.entry-path:WEB}") EntryPath path) {
        return path;
    }
}
