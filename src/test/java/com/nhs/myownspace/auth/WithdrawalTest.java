package com.nhs.myownspace.auth;

import com.nhs.myownspace.auth.dto.KakaoUserInfoDto;
import com.nhs.myownspace.auth.service.KakaoService;
import com.nhs.myownspace.global.exception.ExternalServiceException;
import com.nhs.myownspace.global.storage.service.SupabaseStorageService;
import com.nhs.myownspace.global.storage.service.UploadManagerService;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.Provider;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.entity.UserOauth;
import com.nhs.myownspace.user.repository.UserOauthRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S12: 회원 탈퇴. 되돌릴 수 없으므로 "본인이 탈퇴 화면에서 시작한 요청"일 때만,
 * 카카오 연결을 끊은 뒤 데이터를 한 번에 지운다. 중간에 실패하면 데이터는 그대로 남아야 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
class WithdrawalTest {

    private static final String STATE = "withdraw.0123456789abcdef";
    private static final List<String> TABLES = List.of(
            "schedule", "diary", "my_memory", "book_report", "uploaded_file", "refresh_token", "user_oauth");

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired UserOauthRepository userOauthRepository;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean KakaoService kakaoService;
    @MockitoBean SupabaseStorageService storage;
    @MockitoSpyBean UploadManagerService uploads;

    User me;
    User other;

    @BeforeEach
    void setUp() {
        me = account("kakao-me");
        other = account("kakao-other");
        kakaoLogsInAs("kakao-me");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from uploaded_file_ref");
        TABLES.forEach(t -> jdbc.update("delete from " + t));
        jdbc.update("delete from user_info where id in (?, ?)", me.getId(), other.getId());
    }

    /** 모든 종류의 데이터를 하나씩 가진 회원 */
    private User account(String kakaoId) {
        User user = auth.createUser(kakaoId);
        long id = user.getId();
        userOauthRepository.save(UserOauth.builder().user(user).provider(Provider.KAKAO).providerId(kakaoId).build());
        auth.refreshCookie(user);
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("insert into schedule (title, start_date, user_id) values ('s', ?, ?)", now, id);
        jdbc.update("insert into diary (title, content, today_date, user_id) values ('d', 'c', current_date, ?)", id);
        jdbc.update("insert into my_memory (title, content_html, user_id) values ('m', '<p>x</p>', ?)", id);
        jdbc.update("insert into book_report (book_name, realization, user_id) values ('b', 'r', ?)", id);
        jdbc.update("insert into uploaded_file (path, used, created_at, user_id) values (?, true, ?, ?)", kakaoId + "/used.png", now, id);
        jdbc.update("insert into uploaded_file (path, used, created_at, user_id) values (?, false, ?, ?)", kakaoId + "/temp.png", now, id);
        jdbc.update("""
                insert into uploaded_file_ref (file_id, ref_type, ref_id)
                select f.id, 'MYMEMORY', m.id from uploaded_file f, my_memory m
                where f.user_id = ? and f.used and m.user_id = ?
                """, id, id);
        return user;
    }

    private void kakaoLogsInAs(String kakaoId) {
        when(kakaoService.openSession("code"))
                .thenReturn(new KakaoService.Session("kakao-token", new KakaoUserInfoDto(kakaoId, "n", null)));
    }

    private int rows(String table, User user) {
        return jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class, user.getId());
    }

    private int rowsWithPath(String prefix) {
        return jdbc.queryForObject("select count(*) from uploaded_file where path like ?", Integer.class, prefix + "/%");
    }

    private boolean exists(User user) {
        return jdbc.queryForObject("select count(*) from user_info where id = ?", Integer.class, user.getId()) == 1;
    }

    private void assertUntouched(User user) {
        assertThat(exists(user)).isTrue();
        assertThat(TABLES).allSatisfy(t -> assertThat(rows(t, user)).as(t).isPositive());
    }

    private ResultActions withdraw(String state, Cookie... cookies) throws Exception {
        return mvc.perform(post("/api/auth/kakao/withdraw").cookie(cookies)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"code\",\"state\":\"" + state + "\"}"));
    }

    private ResultActions withdraw() throws Exception {
        return withdraw(STATE, auth.accessCookie(me), new Cookie("oauth_state", STATE));
    }

    @Test
    void 탈퇴하면_내_데이터만_모두_지우고_카카오_연결을_끊고_로그아웃시킨다() throws Exception {
        var response = withdraw().andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse();

        verify(kakaoService).unlink("kakao-token");
        assertThat(exists(me)).isFalse();
        assertThat(TABLES).allSatisfy(t -> assertThat(rows(t, me)).as(t).isZero());
        assertUntouched(other);
        for (String name : List.of("token", "refresh_token", "oauth_state")) {
            assertThat(response.getCookie(name)).as(name).isNotNull();
            assertThat(response.getCookie(name).getMaxAge()).as(name).isZero();
        }

        // 이미지 파일은 커밋된 뒤에, 임시 업로드까지 모두 지운다
        verify(storage, timeout(5000)).delete(argThat(p -> p.size() == 2
                && p.containsAll(List.of("kakao-me/used.png", "kakao-me/temp.png"))));
        verify(uploads, timeout(5000)).purgeReleased(any());
        long deadline = System.currentTimeMillis() + 5000;
        while (rowsWithPath("kakao-me") > 0 && System.currentTimeMillis() < deadline) Thread.sleep(20);
        assertThat(rowsWithPath("kakao-me")).isZero();
    }

    @Test
    void 이미지_파일_삭제가_실패해도_탈퇴는_끝나고_정리_작업이_다시_지운다() throws Exception {
        doThrow(new RuntimeException("storage down")).when(storage).delete(any());

        withdraw().andExpect(status().isOk());

        verify(storage, timeout(5000)).delete(any());
        assertThat(exists(me)).isFalse();
        assertThat(rowsWithPath("kakao-me")).as("지울 파일을 잊지 않는다").isEqualTo(2);

        org.mockito.Mockito.reset(storage);
        uploads.cleanupUnusedBefore(LocalDateTime.now().plusMinutes(1));
        assertThat(rowsWithPath("kakao-me")).isZero();
        verify(storage).delete(argThat(p -> p.contains("kakao-me/used.png")));
    }

    @Test
    void 다른_카카오_계정으로_확인하면_아무것도_지우지_않는다() throws Exception {
        kakaoLogsInAs("kakao-other");

        withdraw().andExpect(status().isBadRequest());

        verify(kakaoService, never()).unlink(anyString());
        assertUntouched(me);
        assertUntouched(other);
    }

    @Test
    void 카카오_확인에_실패하면_아무것도_지우지_않는다() throws Exception {
        when(kakaoService.openSession("code")).thenReturn(null);

        withdraw().andExpect(status().isBadRequest());

        assertUntouched(me);
    }

    @Test
    void 카카오_연결_끊기에_실패하면_아무것도_지우지_않는다() throws Exception {
        doThrow(ExternalServiceException.failed("x", null)).when(kakaoService).unlink("kakao-token");

        withdraw().andExpect(status().isBadGateway());

        assertUntouched(me);
    }

    @Test
    void 삭제_도중_실패하면_모두_되돌린다() throws Exception {
        doThrow(new IllegalStateException("db")).when(uploads).releaseAllOfUser(anyLong());

        withdraw().andExpect(status().isInternalServerError());

        assertUntouched(me);
        verify(storage, never()).delete(any());
    }

    @Test
    void 로그인하지_않았으면_거부() throws Exception {
        withdraw(STATE, new Cookie("oauth_state", STATE)).andExpect(status().isUnauthorized());
        verify(kakaoService, never()).openSession(anyString());
    }

    @Test
    void 탈퇴_화면에서_시작한_요청이_아니면_거부() throws Exception {
        Cookie token = auth.accessCookie(me);
        withdraw(STATE, token).andExpect(status().isBadRequest());
        withdraw(STATE, token, new Cookie("oauth_state", "withdraw.different")).andExpect(status().isBadRequest());
        // 일반 로그인용 state 로는 탈퇴할 수 없다
        withdraw("0123456789abcdef", token, new Cookie("oauth_state", "0123456789abcdef")).andExpect(status().isBadRequest());

        verify(kakaoService, never()).openSession(anyString());
        assertUntouched(me);
    }

    @Test
    void 탈퇴한_회원의_남은_토큰으로는_글을_남길_수_없다() throws Exception {
        Cookie token = auth.accessCookie(me);
        Cookie refresh = auth.refreshCookie(me);
        withdraw().andExpect(status().isOk());

        mvc.perform(get("/api/user/me").cookie(token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/refresh").cookie(refresh)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/diary").cookie(token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"content\":\"c\",\"todayDate\":\"2026-12-22\"}"));
        assertThat(rows("diary", me)).isZero();
    }
}
