package com.nhs.myownspace.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** @Async 사용 (스레드 수/대기열은 application.properties 의 spring.task.execution.*) */
@Configuration
@EnableAsync
public class AsyncConfig {
}
