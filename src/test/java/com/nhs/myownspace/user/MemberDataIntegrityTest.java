package com.nhs.myownspace.user;

import com.nhs.myownspace.global.storage.service.SupabaseStorageService;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.service.AccountDeleter;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DB 에 외래 키를 두지 않으므로, 주인 없는 데이터가 생기지 않는 것을 코드가 보장해야 한다.
 * - 없는(탈퇴한) 회원으로는 아무것도 저장할 수 없다
 * - 그래도 생긴 것은 정리 작업(cron)이 치운다
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
class MemberDataIntegrityTest {

    private static final List<String> TABLES = List.of(
            "schedule", "diary", "my_memory", "book_report", "uploaded_file", "refresh_token", "user_oauth");
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final long GONE = 987_654L;

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired AccountDeleter accountDeleter;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean SupabaseStorageService storage;

    User me;

    @BeforeEach
    void setUp() {
        me = auth.createUser("integrity-me");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from uploaded_file_ref");
        TABLES.forEach(t -> jdbc.update("delete from " + t));
        jdbc.update("delete from user_info where id = ?", me.getId());
    }

    private int rows(String table, long userId) {
        return jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class, userId);
    }

    @Test
    void 테스트_DB에도_운영처럼_외래_키가_없다() {
        assertThat(jdbc.queryForObject("select count(*) from information_schema.referential_constraints", Integer.class))
                .isZero();
    }

    @Test
    void 탈퇴한_회원의_남은_토큰으로는_아무것도_저장할_수_없다() throws Exception {
        Cookie token = auth.accessCookie(me);
        when(storage.uploadPrivate(any(), any(), any())).thenReturn("mymemory/late.png");
        accountDeleter.delete(me.getId());

        Map<String, String> writes = Map.of(
                "/api/schedule", "{\"title\":\"t\",\"startDate\":\"2026-12-22\",\"endDate\":\"2026-12-22\",\"allDay\":true}",
                "/api/diary", "{\"title\":\"t\",\"content\":\"c\",\"todayDate\":\"2026-12-22\"}",
                "/api/mymemory", "{\"title\":\"t\",\"contentHtml\":\"<p>c</p>\",\"imagePaths\":[]}",
                "/api/bookreport", "{\"bookName\":\"b\",\"realization\":\"r\"}");
        for (var write : writes.entrySet()) {
            mvc.perform(post(write.getKey()).cookie(token)
                            .contentType(MediaType.APPLICATION_JSON).content(write.getValue()))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(multipart("/api/uploads/image")
                        .file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                        .param("folder", "MYMEMORY").cookie(token))
                .andExpect(status().isUnauthorized());

        assertThat(TABLES).allSatisfy(t -> assertThat(rows(t, me.getId())).as(t).isZero());
        verify(storage).delete(List.of("mymemory/late.png")); // 이미 올라간 파일도 남기지 않는다
    }

    @Test
    void 정리_작업은_주인_없는_데이터만_치운다() throws Exception {
        LocalDateTime old = LocalDateTime.now().minusDays(3);
        for (long owner : new long[]{me.getId(), GONE}) {
            jdbc.update("insert into diary (title, content, today_date, user_id) values ('d', 'c', current_date, ?)", owner);
            jdbc.update("insert into schedule (title, start_date, user_id) values ('s', ?, ?)", old, owner);
            jdbc.update("insert into my_memory (title, content_html, user_id) values ('m', 'x', ?)", owner);
            jdbc.update("insert into book_report (book_name, realization, user_id) values ('b', 'r', ?)", owner);
            jdbc.update("insert into user_oauth (provider, provider_id, user_id) values ('KAKAO', ?, ?)", "k" + owner, owner);
            jdbc.update("insert into refresh_token (user_id, token_hash, expires_at, created_at) values (?, ?, ?, ?)",
                    owner, "h" + owner, LocalDateTime.now().plusDays(1), old);
            jdbc.update("insert into uploaded_file (path, used, created_at, user_id) values (?, true, ?, ?)", owner + ".png", old, owner);
            jdbc.update("""
                    insert into uploaded_file_ref (file_id, ref_type, ref_id)
                    select f.id, 'MYMEMORY', m.id from uploaded_file f, my_memory m
                    where f.user_id = ? and m.user_id = ?
                    """, owner, owner);
        }
        jdbc.update("insert into uploaded_file_ref (file_id, ref_type, ref_id) values (?, 'MYMEMORY', 1)", GONE);

        mvc.perform(post("/api/cron/cleanup-unused-uploads").header("X-CRON-TOKEN", "test-cron-token"))
                .andExpect(status().isOk());

        assertThat(TABLES)
                .allSatisfy(t -> assertThat(rows(t, GONE)).as(t).isZero())
                .allSatisfy(t -> assertThat(rows(t, me.getId())).as(t).isEqualTo(1));
        assertThat(jdbc.queryForObject("select count(*) from uploaded_file_ref", Integer.class)).isEqualTo(1);
        verify(storage).delete(argThat(p -> p.equals(List.of(GONE + ".png")))); // 주인 없는 파일은 실제로도 지운다
    }
}
