package com.nhs.myownspace.global.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * 서비스 기준 시간대.
 * Render 서버(JVM)는 UTC로 동작하므로 "오늘"처럼 사용자 기준 날짜가 필요한 곳은
 * LocalDate.now() 대신 이 Clock 을 주입받아 LocalDate.now(clock) 으로 계산한다.
 * (테스트에서는 고정 Clock 으로 바꿔서 시간대 버그를 재현/검증할 수 있다)
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock(@Value("${app.time-zone:Asia/Seoul}") String timeZone) {
        return Clock.system(ZoneId.of(timeZone));
    }
}
