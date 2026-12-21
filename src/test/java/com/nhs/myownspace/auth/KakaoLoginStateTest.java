package com.nhs.myownspace.auth;

import com.nhs.myownspace.auth.dto.KakaoUserInfoDto;
import com.nhs.myownspace.auth.service.KakaoService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 로그인 CSRF 방지: 로그인을 시작한 브라우저(oauth_state 쿠키)와 콜백의 state 가 같아야 한다.
 * 공격자가 자기 인가 코드로 만든 주소를 피해자가 열어도 공격자 계정으로 로그인되지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class KakaoLoginStateTest {

    private static final String STATE = "3f0c9a52-state-of-this-browser";

    @Autowired MockMvc mvc;
    @MockitoBean KakaoService kakaoService;

    private static Cookie stateCookie(String value) {
        return new Cookie("oauth_state", value);
    }

    private void assertRejected(MvcResult result) {
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(result.getResponse().getCookie("token")).isNull();
        assertThat(result.getResponse().getCookie("refresh_token")).isNull();
        // 인가 코드를 카카오로 보내지도 않는다
        verify(kakaoService, never()).getUserInfoFromCode(anyString());
    }

    @Test
    void 쿠키와_state가_같으면_로그인되고_state는_한_번만_쓰인다() throws Exception {
        when(kakaoService.getUserInfoFromCode("code")).thenReturn(new KakaoUserInfoDto("1", "me", null));

        MvcResult result = mvc.perform(get("/api/auth/kakao")
                        .param("code", "code").param("state", STATE).cookie(stateCookie(STATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        assertThat(result.getResponse().getCookie("token")).isNotNull();
        Cookie used = result.getResponse().getCookie("oauth_state");
        assertThat(used).as("사용한 state 쿠키는 만료시킨다").isNotNull();
        assertThat(used.getMaxAge()).isZero();
        assertThat(used.getPath()).isEqualTo("/api/auth/kakao");
    }

    @Test
    void state_파라미터가_없으면_거부() throws Exception {
        assertRejected(mvc.perform(get("/api/auth/kakao")
                .param("code", "attacker").cookie(stateCookie(STATE))).andReturn());
    }

    @Test
    void state_쿠키가_없으면_거부() throws Exception {
        assertRejected(mvc.perform(get("/api/auth/kakao")
                .param("code", "attacker").param("state", STATE)).andReturn());
    }

    @Test
    void 쿠키와_state가_다르면_거부() throws Exception {
        assertRejected(mvc.perform(get("/api/auth/kakao")
                .param("code", "attacker").param("state", "attacker-state").cookie(stateCookie(STATE))).andReturn());
    }

    @Test
    void 둘_다_빈_값이면_거부() throws Exception {
        assertRejected(mvc.perform(get("/api/auth/kakao")
                .param("code", "attacker").param("state", "").cookie(stateCookie(""))).andReturn());
    }

    @Test
    void 로그인_쿠키는_HttpOnly_Secure_SameSite_Lax() throws Exception {
        when(kakaoService.getUserInfoFromCode("code")).thenReturn(new KakaoUserInfoDto("1", "me", null));

        var cookies = mvc.perform(get("/api/auth/kakao")
                        .param("code", "code").param("state", STATE).cookie(stateCookie(STATE)))
                .andReturn().getResponse().getHeaders(HttpHeaders.SET_COOKIE);

        assertThat(cookies).filteredOn(c -> c.startsWith("token=") || c.startsWith("refresh_token="))
                .hasSize(2)
                .allSatisfy(c -> assertThat(c).contains("HttpOnly", "Secure", "SameSite=Lax"));
    }
}
