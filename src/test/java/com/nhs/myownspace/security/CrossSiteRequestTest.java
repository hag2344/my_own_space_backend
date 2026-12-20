package com.nhs.myownspace.security;

import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CSRF: CSRF 토큰 대신 두 겹으로 막는다.
 * 1) 쿠키 SameSite=Lax → 다른 사이트의 폼/스크립트 요청에는 쿠키가 안 붙는다
 * 2) CORS 필터가 허용하지 않은 Origin 의 요청을 컨트롤러 전에 403 으로 거부한다
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
@Transactional
class CrossSiteRequestTest {

    private static final String FRONT = "http://localhost:5173";

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;

    @Test
    void 다른_사이트의_폼으로_보낸_업로드는_403() throws Exception {
        User me = auth.createUser("me");
        mvc.perform(multipart("/api/uploads/image")
                        .file(new MockMultipartFile("file", "a.png", "image/png", new byte[]{1}))
                        .param("folder", "MYMEMORY")
                        .cookie(auth.accessCookie(me))
                        .header(HttpHeaders.ORIGIN, "https://evil.example"))
                .andExpect(status().isForbidden());
    }

    @Test
    void 출처를_숨긴_요청도_403() throws Exception {
        mvc.perform(post("/api/auth/logout").header(HttpHeaders.ORIGIN, "null"))
                .andExpect(status().isForbidden());
    }

    @Test
    void 우리_프론트에서_보낸_요청은_통과한다() throws Exception {
        mvc.perform(post("/api/auth/logout").header(HttpHeaders.ORIGIN, FRONT))
                .andExpect(status().isOk());
    }

    @Test
    void 재발급과_로그아웃_쿠키도_SameSite_Lax() throws Exception {
        User me = auth.createUser("me");

        var refreshed = mvc.perform(get("/api/auth/refresh").cookie(auth.refreshCookie(me)))
                .andReturn().getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        var loggedOut = mvc.perform(post("/api/auth/logout"))
                .andReturn().getResponse().getHeaders(HttpHeaders.SET_COOKIE);

        assertThat(refreshed).hasSize(2).allSatisfy(c -> assertThat(c).contains("SameSite=Lax"));
        assertThat(loggedOut).hasSize(2).allSatisfy(c -> assertThat(c).contains("SameSite=Lax", "Max-Age=0"));
    }
}
