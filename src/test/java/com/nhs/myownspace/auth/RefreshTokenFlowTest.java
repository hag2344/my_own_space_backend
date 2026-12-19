package com.nhs.myownspace.auth;

import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Refresh Token 교체(rotation)·재사용 감지·로그아웃 폐기.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
@Transactional
class RefreshTokenFlowTest {

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;

    private MvcResult refresh(Cookie refreshCookie) throws Exception {
        return mvc.perform(get("/api/auth/refresh").cookie(refreshCookie)).andReturn();
    }

    private static Cookie newRefreshCookie(MvcResult result) {
        Cookie c = result.getResponse().getCookie("refresh_token");
        assertThat(c).as("refresh 응답에 새 refresh_token 쿠키가 있어야 한다").isNotNull();
        return c;
    }

    @Test
    void refresh하면_access와_refresh가_모두_새로_발급된다() throws Exception {
        User me = auth.createUser("me");
        Cookie old = auth.refreshCookie(me);

        MvcResult result = refresh(old);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getCookie("token")).isNotNull();
        assertThat(newRefreshCookie(result).getValue()).isNotEqualTo(old.getValue());
    }

    @Test
    void 새로_받은_refresh_토큰으로_다시_refresh할_수_있다() throws Exception {
        User me = auth.createUser("me");
        Cookie rotated = newRefreshCookie(refresh(auth.refreshCookie(me)));

        assertThat(refresh(rotated).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void 이미_교체된_refresh_토큰을_재사용하면_401이고_새_토큰도_폐기된다() throws Exception {
        User me = auth.createUser("me");
        Cookie old = auth.refreshCookie(me);
        Cookie rotated = newRefreshCookie(refresh(old));

        // 탈취된 옛 토큰 재사용 → 거부
        assertThat(refresh(old).getResponse().getStatus()).isEqualTo(401);
        // 재사용이 감지되면 그 사용자의 refresh 토큰은 모두 무효
        assertThat(refresh(rotated).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void 로그아웃한_refresh_토큰은_더_이상_쓸_수_없다() throws Exception {
        User me = auth.createUser("me");
        Cookie rt = auth.refreshCookie(me);

        mvc.perform(post("/api/auth/logout").cookie(rt)).andExpect(status().isOk());

        assertThat(refresh(rt).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void access_토큰을_refresh_쿠키에_넣으면_401() throws Exception {
        User me = auth.createUser("me");
        Cookie accessAsRefresh = new Cookie("refresh_token", auth.accessCookie(me).getValue());

        assertThat(refresh(accessAsRefresh).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void refresh_쿠키가_없으면_401() throws Exception {
        mvc.perform(get("/api/auth/refresh")).andExpect(status().isUnauthorized());
    }
}
