package com.nhs.myownspace.repository;

import com.nhs.myownspace.diary.dto.DiaryRequestDto;
import com.nhs.myownspace.diary.service.DiaryService;
import com.nhs.myownspace.global.exception.UnauthorizedException;
import com.nhs.myownspace.mymemory.dto.MyMemoryRequestDto;
import com.nhs.myownspace.mymemory.service.MyMemoryService;
import com.nhs.myownspace.support.IntegrationTestSupport;
import com.nhs.myownspace.user.service.AccountDeleter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** 탈퇴 삭제를 실제 PostgreSQL + 운영과 같은 스키마에서 확인 */
class AccountDeletionIT extends IntegrationTestSupport {

    @Autowired AccountDeleter accountDeleter;
    @Autowired DiaryService diaryService;
    @Autowired MyMemoryService myMemoryService;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    private long account(String name) {
        long id = jdbc.queryForObject("insert into user_info (nickname) values (?) returning id", Long.class, name);
        jdbc.update("insert into user_oauth (provider, provider_id, user_id) values ('KAKAO', ?, ?)", name, id);
        jdbc.update("insert into refresh_token (user_id, token_hash, expires_at, created_at) values (?, ?, now(), now())", id, name);
        jdbc.update("insert into schedule (title, start_date, user_id) values ('s', now(), ?)", id);
        jdbc.update("insert into diary (title, content, today_date, user_id) values ('d', 'c', now(), ?)", id);
        long memory = jdbc.queryForObject("insert into my_memory (title, content_html, user_id) values ('m', 'x', ?) returning id", Long.class, id);
        jdbc.update("insert into book_report (book_name, realization, user_id) values ('b', 'r', ?)", id);
        long file = jdbc.queryForObject("insert into uploaded_file (path, used, created_at, user_id) values (?, true, now(), ?) returning id",
                Long.class, name + ".png", id);
        jdbc.update("insert into uploaded_file_ref (file_id, ref_type, ref_id) values (?, 'MYMEMORY', ?)", file, memory);
        return id;
    }

    /** 나중에 추가되는 테이블도 빠뜨리지 않도록, user_id 칼럼이 있는 테이블을 DB 에서 직접 찾는다 */
    private List<String> tablesReferencingUser() {
        return jdbc.queryForList("""
                select table_name from information_schema.columns
                where table_schema = 'public' and column_name = 'user_id'
                """, String.class);
    }

    private int rows(String table, long userId) {
        return jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class, userId);
    }

    @Test
    void 회원을_가리키는_모든_테이블에서_그_회원의_데이터만_지운다() {
        long me = account("it-me");
        long other = account("it-other");
        assertThat(tablesReferencingUser()).hasSizeGreaterThanOrEqualTo(7)
                .allSatisfy(t -> assertThat(rows(t, me)).as("테스트 데이터가 없는 테이블: " + t).isPositive());

        accountDeleter.delete(me);

        assertThat(jdbc.queryForObject("select count(*) from user_info where id = ?", Integer.class, me)).isZero();
        assertThat(tablesReferencingUser())
                .allSatisfy(t -> assertThat(rows(t, me)).as(t).isZero())
                .allSatisfy(t -> assertThat(rows(t, other)).as(t).isEqualTo(1));
        // 저장소가 응답하지 않는 환경이므로 파일 기록은 주인 없이 "지울 대상"으로 남는다
        assertThat(jdbc.queryForMap("select user_id, used from uploaded_file where path = 'it-me.png'"))
                .containsEntry("user_id", null).containsEntry("used", false);

        accountDeleter.delete(other);
    }

    @Test
    void 삭제하는_동안_들어온_저장은_기다렸다가_거부된다() throws Exception {
        long me = account("it-race");
        DiaryRequestDto req = new DiaryRequestDto();
        req.setTitle("late");
        req.setContent("c");
        req.setTodayDate("2026-12-22");

        assertRejectedAfterDeletion(me, () -> diaryService.create(me, req));
    }

    @Test
    void 삭제하는_동안_들어온_수정이_지운_이미지_기록을_되살리지_않는다() throws Exception {
        long me = account("it-race-edit");
        long memory = jdbc.queryForObject("select id from my_memory where user_id = ?", Long.class, me);
        MyMemoryRequestDto req = new MyMemoryRequestDto();
        req.setTitle("late");
        req.setContentHtml("<p>c</p>");
        req.setImagePaths(List.of("it-race-edit.png"));

        assertRejectedAfterDeletion(me, () -> myMemoryService.update(me, memory, req));
        assertThat(jdbc.queryForObject("select count(*) from uploaded_file_ref r where not exists (select 1 from my_memory m where m.id = r.ref_id)",
                Integer.class)).isZero();
    }

    private void assertRejectedAfterDeletion(long me, Runnable write) throws Exception {
        CompletableFuture<Throwable> result = tx.execute(status -> {
            accountDeleter.delete(me);
            CompletableFuture<Throwable> late = CompletableFuture.supplyAsync(() -> catchThrowable(write::run));
            assertThat(catchThrowable(() -> late.get(700, TimeUnit.MILLISECONDS)))
                    .isInstanceOf(java.util.concurrent.TimeoutException.class);
            return late;
        });

        assertThat(result.get(5, TimeUnit.SECONDS)).isInstanceOf(UnauthorizedException.class);
        assertThat(tablesReferencingUser()).allSatisfy(t -> assertThat(rows(t, me)).as(t).isZero());
    }
}
