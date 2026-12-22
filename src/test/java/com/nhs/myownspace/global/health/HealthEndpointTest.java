package com.nhs.myownspace.global.health;

import com.nhs.myownspace.support.TestAuth;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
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
@Import(TestAuth.class)
class HealthEndpointTest {

    @Autowired MockMvc mvc;
    @MockitoBean DatabaseHealth database;

    @Test
    void 로그인_없이_상태와_배포된_커밋만_알려준다() throws Exception {
        when(database.isUp()).thenReturn(true);
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.commit").value("abc1234"))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void DB가_응답하지_않으면_503() throws Exception {
        when(database.isUp()).thenReturn(false);
        mvc.perform(get("/api/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.length()").value(2));
    }
}
