package com.nhs.myownspace.repository;

import com.nhs.myownspace.support.IntegrationTestSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V6: 이미지와 글을 여러 개로 연결하는 uploaded_file_ref 를 만들고, 기존 데이터로 채운다.
 * - 글이 실제로 쓰고 있는 이미지(추억 image_paths_json, 독서기록 image_path)를 연결
 * - 예전 ref 칼럼이 가리키는 글이 아직 있으면 그것도 연결
 * - 예전 버그(B6)로 ref 가 다른 글로 덮어써진 이미지도 두 글 모두에 연결된다
 * 별도 DB 에 V5 까지 적용 → 옛 데이터 입력 → 나머지 적용 순서로 운영 상황을 재현한다.
 */
class SharedImageRefMigrationIT extends IntegrationTestSupport {

    @Autowired JdbcTemplate mainDb;

    @Test
    void 기존_글이_쓰는_이미지를_모두_연결한다() {
        mainDb.execute("create database shared_image_ref");
        var ds = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/shared_image_ref"),
                POSTGRES.getUsername(), POSTGRES.getPassword());
        var jdbc = new JdbcTemplate(ds);

        flyway(ds, "5").migrate();
        jdbc.update("insert into user_info (id, nickname) values (1, 'me'), (2, 'other')");
        memory(jdbc, 10, 1, "[\"m/a.png\",\"m/shared.png\"]");
        memory(jdbc, 11, 1, "[\"m/shared.png\"]");
        memory(jdbc, 12, 1, null);
        memory(jdbc, 13, 1, "");
        memory(jdbc, 14, 2, "[\"m/a.png\"]");   // 남의 글이 같은 경로를 적어도 내 파일과 연결하지 않는다
        jdbc.update("""
                insert into book_report (id, user_id, book_name, realization, image_path)
                values (20, 1, 'b', 'r', 'b/cover.png'), (21, 1, 'b', 'r', null)
                """);
        file(jdbc, 100, "m/a.png", true, "MYMEMORY", 10L);
        file(jdbc, 101, "m/shared.png", true, "MYMEMORY", 11L);   // B6 로 10 이 아닌 11 만 기록됨
        file(jdbc, 102, "b/cover.png", true, "BOOKREPORT", 20L);
        file(jdbc, 103, "m/temp.png", false, null, null);         // 저장 전 임시 업로드
        file(jdbc, 104, "m/gone.png", true, "MYMEMORY", 99L);     // 가리키는 글이 없음

        flyway(ds, "latest").migrate();

        assertThat(refs(jdbc, 100)).containsExactly("MYMEMORY:10");
        assertThat(refs(jdbc, 101)).containsExactly("MYMEMORY:10", "MYMEMORY:11");
        assertThat(refs(jdbc, 102)).containsExactly("BOOKREPORT:20");
        assertThat(refs(jdbc, 103)).isEmpty();
        assertThat(refs(jdbc, 104)).isEmpty();
        assertThat(used(jdbc, 103)).isFalse();
        assertThat(used(jdbc, 104)).as("확실하지 않은 파일은 지울 대상으로 바꾸지 않는다").isTrue();

        // 같은 이미지-글 연결은 한 번만
        assertThat(jdbc.queryForObject("""
                select count(*) from pg_indexes
                where tablename = 'uploaded_file_ref' and indexdef ilike '%unique%'
                """, Integer.class)).isPositive();
    }

    private static Flyway flyway(DriverManagerDataSource ds, String target) {
        return Flyway.configure().dataSource(ds)
                .locations("classpath:db/migration", "classpath:db/callback")
                .target(target).load();
    }

    private static void memory(JdbcTemplate jdbc, long id, long userId, String pathsJson) {
        jdbc.update("insert into my_memory (id, user_id, title, content_html, image_paths_json) values (?, ?, 't', '<p>x</p>', ?)",
                id, userId, pathsJson);
    }

    private static void file(JdbcTemplate jdbc, long id, String path, boolean used, String refType, Long refId) {
        jdbc.update("""
                insert into uploaded_file (id, user_id, path, used, ref_type, ref_id, created_at)
                values (?, 1, ?, ?, ?, ?, now())
                """, id, path, used, refType, refId);
    }

    private static List<String> refs(JdbcTemplate jdbc, long fileId) {
        return jdbc.queryForList("""
                select ref_type || ':' || ref_id from uploaded_file_ref where file_id = ? order by ref_type, ref_id
                """, String.class, fileId);
    }

    private static boolean used(JdbcTemplate jdbc, long fileId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select used from uploaded_file where id = ?", Boolean.class, fileId));
    }
}
