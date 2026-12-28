package com.nhs.myownspace.repository;

import com.nhs.myownspace.support.IntegrationTestSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 빈 PostgreSQL 에 Flyway 마이그레이션을 처음부터 적용했을 때
 * - 모든 마이그레이션이 성공하고
 * - Hibernate ddl-auto=validate 가 통과하며 (= 이 클래스의 컨텍스트가 뜬다는 것 자체가 검증)
 * - 앱 테이블 전부에 RLS 가 켜져 있는지 확인한다.
 *
 * 운영 DB 는 V1 을 실행하지 않고 baseline 처리되므로,
 * V1 이 운영 구조와 같아야 한다는 점은 이 테스트 + 운영의 validate 로 함께 보장한다.
 */
class FlywayMigrationIT extends IntegrationTestSupport {

    private static final List<String> APP_TABLES = List.of(
            "user_info", "user_oauth", "schedule", "diary", "my_memory", "book_report", "uploaded_file",
            "refresh_token", "uploaded_file_ref"
    );

    @Autowired Flyway flyway;
    @Autowired JdbcTemplate jdbc;

    @Test
    void 모든_마이그레이션이_성공적으로_적용된다() {
        var info = flyway.info();
        assertThat(info.pending()).isEmpty();
        assertThat(info.current()).isNotNull();
        assertThat(info.applied()).allSatisfy(m -> assertThat(m.getState().isFailed()).isFalse());
    }

    /** 정합성은 코드가 지킨다 (MemberGuard, AccountDeleter, OrphanCleaner) */
    @Test
    void 외래_키를_두지_않는다() {
        assertThat(jdbc.queryForList("""
                select conname from pg_constraint
                where contype = 'f' and connamespace = 'public'::regnamespace
                """, String.class)).isEmpty();
    }

    @Test
    void 앱_테이블과_마이그레이션_기록_테이블에는_RLS가_켜져_있다() {
        List<String> rlsOff = jdbc.queryForList("""
                select c.relname
                from pg_class c join pg_namespace n on n.oid = c.relnamespace
                where n.nspname = 'public' and c.relkind = 'r' and not c.relrowsecurity
                """, String.class);

        assertThat(rlsOff).isEmpty();

        List<String> tables = jdbc.queryForList("""
                select tablename from pg_tables where schemaname = 'public'
                """, String.class);
        assertThat(tables).containsAll(APP_TABLES).contains("flyway_schema_history");
    }
}
