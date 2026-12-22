package com.nhs.myownspace.global.config;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.Map;

/** @Async 사용 (스레드 수/대기열은 application.properties 의 spring.task.execution.*) */
@Configuration
@EnableAsync
public class AsyncConfig {

    /** 응답 뒤에 실행되는 작업의 로그에도 원래 요청의 번호가 남게 한다 */
    @Bean
    public TaskDecorator requestIdTaskDecorator() {
        return task -> {
            Map<String, String> context = MDC.getCopyOfContextMap();
            return () -> {
                if (context != null) MDC.setContextMap(context);
                try {
                    task.run();
                } finally {
                    MDC.clear();
                }
            };
        };
    }
}
