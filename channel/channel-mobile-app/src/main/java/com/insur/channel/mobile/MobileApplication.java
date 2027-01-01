package com.insur.channel.mobile;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;
import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * 모바일 앱 서버. 웹(channel-app)과 같은 고객·상품·청약 모듈을 묶어 따로 배포한다. 같은 channel 스키마와 같은 기간계 채널
 * (ch-direct, 판매채널 20)을 쓰고, 청약에는 가입 경로 APP 을 남긴다. 로그인은 세션 대신 앱 토큰이다.
 */
@SpringBootApplication(scanBasePackages = "com.insur.channel")
@MapperScan(basePackages = "com.insur.channel", annotationClass = Mapper.class)
public class MobileApplication {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone(SEOUL));
        SpringApplication.run(MobileApplication.class, args);
    }

    /** 업무 시각 (서울) */
    @Bean
    Clock businessClock() {
        return Clock.system(SEOUL);
    }
}
