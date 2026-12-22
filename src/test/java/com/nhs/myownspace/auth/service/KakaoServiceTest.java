package com.nhs.myownspace.auth.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.MockServerRestTemplateCustomizer;
import org.springframework.boot.web.client.RestTemplateBuilder;
import com.nhs.myownspace.global.exception.ExternalServiceException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** 카카오 API 호출: 요청 형식과 "비밀값을 로그에 남기지 않기" */
@ExtendWith(OutputCaptureExtension.class)
class KakaoServiceTest {

    private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
    private static final String USER_URL = "https://kapi.kakao.com/v2/user/me";

    private static final String UNLINK_URL = "https://kapi.kakao.com/v1/user/unlink";

    private final MockServerRestTemplateCustomizer customizer = new MockServerRestTemplateCustomizer();
    private final KakaoService service =
            new KakaoService(new RestTemplateBuilder(customizer), "rest-key", "https://front.example");
    private final MockRestServiceServer kakao = customizer.getServer();

    @Test
    void 인가_코드로_사용자_정보를_가져온다() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", "rest-key");
        form.add("redirect_uri", "https://front.example/oauth/kakao");
        form.add("code", "the-code");
        kakao.expect(requestTo(TOKEN_URL)).andExpect(content().formData(form))
                .andRespond(withSuccess("{\"access_token\":\"kakao-token\"}", MediaType.APPLICATION_JSON));
        kakao.expect(requestTo(USER_URL)).andExpect(header("Authorization", "Bearer kakao-token"))
                .andRespond(withSuccess("""
                        {"id":42,"kakao_account":{"profile":{"nickname":"me","profile_image_url":"http://k.kakaocdn.net/a.jpg"}}}
                        """, MediaType.APPLICATION_JSON));

        var user = service.getUserInfoFromCode("the-code");

        assertThat(user.getProviderId()).isEqualTo("42");
        assertThat(user.getNickname()).isEqualTo("me");
        assertThat(user.getProfileImage()).isEqualTo("https://k.kakaocdn.net/a.jpg");
        kakao.verify();
    }

    @Test
    void 인가_코드에_특수문자가_있어도_다른_파라미터가_끼어들지_못한다() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", "rest-key");
        form.add("redirect_uri", "https://front.example/oauth/kakao");
        form.add("code", "x&client_id=other");
        kakao.expect(requestTo(TOKEN_URL)).andExpect(content().formData(form))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThat(service.getUserInfoFromCode("x&client_id=other")).isNull();
        kakao.verify();
    }

    @Test
    void 실패해도_인가_코드와_카카오_응답_본문을_로그에_남기지_않는다(CapturedOutput output) {
        kakao.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_grant\",\"error_code\":\"KOE320\","
                        + "\"error_description\":\"authorization code not found for code=secret-code\"}"));

        assertThat(service.getUserInfoFromCode("secret-code")).isNull();

        assertThat(output.getAll()).doesNotContain("secret-code");
        // 원인을 찾을 수 있게 상태 코드와 카카오 오류 코드는 남긴다
        assertThat(output.getAll()).contains("400", "KOE320");
    }

    @Test
    void 사용자_조회가_실패해도_토큰과_응답_본문을_로그에_남기지_않는다(CapturedOutput output) {
        kakao.expect(requestTo(TOKEN_URL))
                .andRespond(withSuccess("{\"access_token\":\"secret-token\"}", MediaType.APPLICATION_JSON));
        kakao.expect(requestTo(USER_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"msg\":\"bad token secret-token\",\"code\":-401}"));

        assertThat(service.getUserInfoFromCode("secret-code")).isNull();

        assertThat(output.getAll()).doesNotContain("secret-token", "secret-code").contains("401");
    }

    @Test
    void 사용자_토큰으로_카카오_연결을_끊는다() {
        kakao.expect(requestTo(UNLINK_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer kakao-token"))
                .andRespond(withSuccess("{\"id\":42}", MediaType.APPLICATION_JSON));

        service.unlink("kakao-token");

        kakao.verify();
    }

    @Test
    void 연결_끊기에_실패하면_알리고_토큰은_로그에_남기지_않는다(CapturedOutput output) {
        kakao.expect(requestTo(UNLINK_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"msg\":\"bad token secret-token\",\"code\":-401}"));

        assertThatThrownBy(() -> service.unlink("secret-token"))
                .isInstanceOf(ExternalServiceException.class).hasNoCause();
        assertThat(output.getAll()).doesNotContain("secret-token").contains("401");
    }
}
