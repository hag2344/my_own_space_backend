package com.nhs.myownspace.global.logging;

import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A11: 요청마다 번호를 붙여, 오류 로그가 어떤 요청에서 났는지 찾을 수 있게 한다.
 * 주소의 쿼리 문자열(카카오 인가 코드, 검색어)은 로그에 남기지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
@Import({TestAuth.class, RequestLogTest.Boom.class})
@Transactional
class RequestLogTest {

    @TestConfiguration
    @RestController
    static class Boom {
        @GetMapping("/api/auth/test-boom")
        String boom() {
            throw new IllegalStateException("boom");
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired AsyncTaskExecutor executor;

    private static List<String> linesWith(CapturedOutput output, String text) {
        return output.getOut().lines().filter(l -> l.contains(text)).toList();
    }

    @Test
    void 요청마다_다른_번호와_결과를_한_줄로_남긴다(CapturedOutput output) throws Exception {
        User me = auth.createUser("me");
        String id = mvc.perform(get("/api/diary").cookie(auth.accessCookie(me)))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader("X-Request-Id");
        String other = mvc.perform(get("/api/diary"))
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getHeader("X-Request-Id");

        assertThat(id).isNotBlank().isNotEqualTo(other);
        assertThat(linesWith(output, "GET /api/diary 200")).singleElement().asString()
                .contains("INFO", id, "user=" + me.getId());
        assertThat(linesWith(output, "GET /api/diary 401")).singleElement().asString()
                .contains("INFO", other).doesNotContain("user=" + me.getId());
        assertThat(MDC.getCopyOfContextMap()).as("다음 요청에 섞이지 않게 비운다").isNullOrEmpty();
    }

    @Test
    void 서버_오류는_WARN으로_남고_오류_로그와_번호가_같다(CapturedOutput output) throws Exception {
        String id = mvc.perform(get("/api/auth/test-boom"))
                .andExpect(status().isInternalServerError()).andReturn().getResponse().getHeader("X-Request-Id");

        assertThat(linesWith(output, "GET /api/auth/test-boom 500")).singleElement().asString().contains("WARN", id);
        assertThat(linesWith(output, "서버 오류")).singleElement().asString().contains("ERROR", id);
    }

    @Test
    void 쿼리_문자열과_밖에서_보낸_번호는_로그에_남기지_않는다(CapturedOutput output) throws Exception {
        String id = mvc.perform(get("/api/auth/kakao?code=secret-code&state=secret-state").header("X-Request-Id", "forged-id"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getHeader("X-Request-Id");

        assertThat(id).isNotEqualTo("forged-id");
        assertThat(linesWith(output, "GET /api/auth/kakao 400")).hasSize(1);
        assertThat(output.getAll()).doesNotContain("secret-code", "secret-state", "forged-id");
    }

    @Test
    void 주기적인_상태_확인은_로그를_채우지_않는다(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/auth/server/alive")).andExpect(status().isOk());

        assertThat(linesWith(output, "/api/auth/server/alive")).isEmpty();
    }

    @Test
    void 응답_뒤에_실행되는_작업의_로그에도_요청_번호가_남는다(CapturedOutput output) throws Exception {
        Logger log = LoggerFactory.getLogger("com.nhs.myownspace.test");
        MDC.put("requestId", "req-async");
        try {
            executor.submit(() -> log.info("뒤에서 실행")).get(5, TimeUnit.SECONDS);
        } finally {
            MDC.clear();
        }
        executor.submit(() -> log.info("다른 작업")).get(5, TimeUnit.SECONDS);

        assertThat(linesWith(output, "뒤에서 실행")).singleElement().asString().contains("req-async");
        assertThat(linesWith(output, "다른 작업")).singleElement().asString().doesNotContain("req-async");
    }
}
