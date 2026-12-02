package com.insur.channel.app;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;
import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * 채널계 다이렉트 웹 앱 (고객 웹 + MCP 서버). 모듈(customer, product, policy, mcp)을 하나로 묶어 배포한다. 모바일 앱 서버(channel-mobile-app)는 따로 배포한다.
 * 기간계는 HTTP 로만 부른다 (channel-core-client, 채널 토큰). DB 는 같은 Postgres 의 channel 스키마만 쓴다.
 */
@SpringBootApplication(scanBasePackages = "com.insur.channel")
@MapperScan(basePackages = "com.insur.channel", annotationClass = Mapper.class)
public class ChannelApplication {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone(SEOUL));
        SpringApplication.run(ChannelApplication.class, args);
    }

    /** 업무 시각 (서울). 시험은 고정 시각으로 바꾼다 */
    @Bean
    Clock businessClock() {
        return Clock.system(SEOUL);
    }
}
