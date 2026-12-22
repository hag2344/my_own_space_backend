package com.nhs.myownspace.global.health;

import com.nhs.myownspace.support.TestAuth;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A7: 서버 상태(DB 포함)와 배포된 버전을 로그인 없이 확인하는 주소.
 * 공개 주소이므로 상태와 커밋 외의 내부 정보는 보이지 않아야 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "RENDER_GIT_COMMIT=abc1234")
@Import({TestAuth.class, HealthEndpointTest.FakeDatabaseHealth.class})
class HealthEndpointTest {

    static final AtomicInteger CHECKS = new AtomicInteger();
    static volatile boolean databaseUp = true;

    /** 기본 DB 점검("db")을 대신해 DB 장애를 흉내 낸다 */
    @TestConfiguration
    static class FakeDatabaseHealth {
        @Bean
        HealthIndicator dbHealthIndicator() {
            return () -> {
                CHECKS.incrementAndGet();
                return databaseUp ? Health.up().build() : Health.down().withDetail("error", "secret-host").build();
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;

    private void waitForCacheToExpire() throws InterruptedException {
        Thread.sleep(5_200);
    }

    @Test
    void DB_상태를_알려주되_자주_불러도_DB를_매번_확인하지_않는다() throws Exception {
        databaseUp = true;
        CHECKS.set(0);
        waitForCacheToExpire();
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist());
        }
        assertThat(CHECKS.get()).isEqualTo(1);

        databaseUp = false;
        waitForCacheToExpire();
        String body = mvc.perform(get("/actuator/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("secret-host");
    }

    @Test
    void 배포된_커밋을_알려준다() throws Exception {
        mvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.commit").value("abc1234"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @Transactional
    void 다른_관리_주소는_로그인해도_열리지_않는다() throws Exception {
        var token = auth.accessCookie(auth.createUser("me"));
        for (String path : new String[]{"env", "beans", "loggers", "heapdump", "metrics"}) {
            mvc.perform(get("/actuator/" + path)).andExpect(status().isUnauthorized());
            mvc.perform(get("/actuator/" + path).cookie(token)).andExpect(status().isNotFound());
        }
    }
}
