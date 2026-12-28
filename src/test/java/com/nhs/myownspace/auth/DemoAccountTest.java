package com.nhs.myownspace.auth;

import com.jayway.jsonpath.JsonPath;
import com.nhs.myownspace.global.storage.service.SupabaseStorageService;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.service.AccountDeleter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 테스트 계정: 가입 없이 둘러보는 24시간짜리 계정.
 * 사람마다 따로 만들고, 같은 브라우저에서는 이어서 쓴다. 누구나 만들 수 있으므로 양을 제한한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "demo.max-accounts=3")
@Import(TestAuth.class)
class DemoAccountTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 0, 0, 0, 0};

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired AccountDeleter accountDeleter;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean SupabaseStorageService storage;

    @AfterEach
    void cleanUp() {
        demoIds().forEach(accountDeleter::delete);
    }

    private List<Long> demoIds() {
        return jdbc.queryForList("select id from user_info where demo_expires_at is not null order by id", Long.class);
    }

    private MockHttpServletResponse demoLogin(Cookie... cookies) throws Exception {
        var request = post("/api/auth/demo");
        if (cookies.length > 0) request.cookie(cookies);
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
    }

    private ResultActions writeDiary(Cookie token, String title, String content) throws Exception {
        return mvc.perform(post("/api/diary").cookie(token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"" + title + "\",\"content\":\"" + content + "\",\"todayDate\":\"2026-12-22\"}"));
    }

    private ResultActions searchDiary(Cookie token, String q) throws Exception {
        return mvc.perform(get("/api/diary").param("q", q).cookie(token)).andExpect(status().isOk());
    }

    /** 만든 지 age 만큼 지난 것처럼 바꾼다 */
    private void age(long userId, Duration age) {
        jdbc.update("update user_info set demo_expires_at = ? where id = ?",
                OffsetDateTime.now().plusHours(24).minus(age), userId);
    }

    @Test
    void 누르면_예시_글이_든_계정으로_바로_로그인된다() throws Exception {
        MockHttpServletResponse login = demoLogin();

        assertThat(login.getHeaders(HttpHeaders.SET_COOKIE)).hasSize(3)
                .allSatisfy(c -> assertThat(c).contains("HttpOnly", "Secure", "SameSite=Lax"));
        assertThat(login.getCookie("demo_key").getMaxAge()).isBetween(86_300, 86_400);

        Cookie token = login.getCookie("token");
        mvc.perform(get("/api/user/me").cookie(token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("테스트 계정"))
                .andExpect(jsonPath("$.data.demoExpiresAt").isNotEmpty());
        for (String url : List.of("/api/diary", "/api/mymemory", "/api/bookreport")) {
            mvc.perform(get(url).cookie(token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items").isNotEmpty());
        }
        mvc.perform(get("/api/home/summary").cookie(token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.todaySchedules").isNotEmpty());
    }

    @Test
    void 일반_회원의_정보에는_테스트_계정_표시가_없다() throws Exception {
        User member = auth.createUser("member");
        mvc.perform(get("/api/user/me").cookie(auth.accessCookie(member)))
                .andExpect(jsonPath("$.data.demoExpiresAt").doesNotExist());
        accountDeleter.delete(member.getId());
    }

    @Test
    void 같은_브라우저에서_다시_들어오면_쓰던_계정으로_이어진다() throws Exception {
        MockHttpServletResponse first = demoLogin();
        writeDiary(first.getCookie("token"), "mine", "c").andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").cookie(first.getCookie("refresh_token"))).andExpect(status().isOk());

        MockHttpServletResponse again = demoLogin(first.getCookie("demo_key"));

        assertThat(demoIds()).hasSize(1);
        searchDiary(again.getCookie("token"), "mine").andExpect(jsonPath("$.data.items.length()").value(1));
    }

    @Test
    void 다른_사람은_다른_계정이고_서로의_글이_보이지_않는다() throws Exception {
        MockHttpServletResponse a = demoLogin();
        MockHttpServletResponse b = demoLogin(new Cookie("demo_key", "guessed-key"));
        writeDiary(a.getCookie("token"), "secret", "c").andExpect(status().isOk());

        assertThat(demoIds()).hasSize(2);
        searchDiary(b.getCookie("token"), "secret").andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    void 이어_쓰기용_값은_원문을_저장하지_않는다() throws Exception {
        String key = demoLogin().getCookie("demo_key").getValue();

        String stored = jdbc.queryForObject("select demo_key_hash from user_info where id = ?", String.class, demoIds().get(0));
        assertThat(key).hasSizeGreaterThanOrEqualTo(43); // 256비트
        assertThat(stored).hasSize(64).isNotEqualTo(key);
    }

    @Test
    void 기간이_지나면_쓸_수_없고_다시_누르면_새_계정이_된다() throws Exception {
        MockHttpServletResponse old = demoLogin();
        long oldId = demoIds().get(0);
        age(oldId, Duration.ofHours(25));

        writeDiary(old.getCookie("token"), "late", "c").andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/refresh").cookie(old.getCookie("refresh_token"))).andExpect(status().isUnauthorized());

        demoLogin(old.getCookie("demo_key"));
        assertThat(demoIds()).hasSize(1).doesNotContain(oldId);
        assertThat(jdbc.queryForObject("select count(*) from diary where user_id = ?", Integer.class, oldId)).isZero();
    }

    @Test
    void 정리_작업은_기간이_지난_테스트_계정만_지운다() throws Exception {
        demoLogin();
        demoLogin();
        List<Long> ids = demoIds();
        age(ids.get(0), Duration.ofHours(25));

        mvc.perform(post("/api/cron/cleanup-unused-uploads").header("X-CRON-TOKEN", "test-cron-token"))
                .andExpect(status().isOk());

        assertThat(demoIds()).containsExactly(ids.get(1));
    }

    @Test
    void 가득_차면_기다려_달라고_하고_한_시간_넘은_계정부터_비운다() throws Exception {
        for (int i = 0; i < 3; i++) demoLogin();
        List<Long> ids = demoIds();

        mvc.perform(post("/api/auth/demo")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(containsString("잠시 뒤")));
        assertThat(demoIds()).isEqualTo(ids);

        age(ids.get(1), Duration.ofHours(2));
        demoLogin();
        assertThat(demoIds()).hasSize(3).doesNotContain(ids.get(1));
    }

    @Test
    void 테스트_계정은_글_개수와_길이가_제한되고_사진을_올릴_수_없다() throws Exception {
        Cookie token = demoLogin().getCookie("token");
        long id = demoIds().get(0);

        writeDiary(token, "long", "가".repeat(10_001)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("테스트 계정")));
        long diaryId = jdbc.queryForObject("select min(id) from diary where user_id = ?", Long.class, id);
        mvc.perform(put("/api/diary/" + diaryId).cookie(token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"t\",\"content\":\"" + "가".repeat(10_001) + "\",\"todayDate\":\"2026-12-22\"}"))
                .andExpect(status().isBadRequest());

        int left = 20 - jdbc.queryForObject("select count(*) from diary where user_id = ?", Integer.class, id);
        for (int i = 0; i < left; i++) writeDiary(token, "t", "c").andExpect(status().isOk());
        writeDiary(token, "t", "c").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("20개")));

        mvc.perform(multipart("/api/uploads/image").file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                        .param("folder", "MYMEMORY").cookie(token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("사진")));
        verify(storage, never()).uploadPrivate(any(), any(), any());
    }

    @Test
    void 일반_회원에게는_테스트_계정의_제한이_없다() throws Exception {
        User member = auth.createUser("member");
        writeDiary(auth.accessCookie(member), "long", "가".repeat(10_001)).andExpect(status().isOk());
        accountDeleter.delete(member.getId());
    }

    @Test
    void 다른_사이트에서_몰래_로그인시킬_수_없다() throws Exception {
        mvc.perform(post("/api/auth/demo").header(HttpHeaders.ORIGIN, "https://evil.example"))
                .andExpect(status().isForbidden());
        assertThat(demoIds()).isEmpty();
    }
}
