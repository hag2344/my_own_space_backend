package com.nhs.myownspace.repository;

import com.nhs.myownspace.support.IntegrationTestSupport;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StreamUtils;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 운영 DB 첫 배포 시나리오 재현:
 * "테이블은 이미 있고(예전 ddl-auto=update 로 생성), Flyway 기록 테이블은 없는" DB 에서
 * - V1 은 실행되지 않고 baseline 으로 표시되며 (기존 데이터 보존)
 * - V2 부터만 적용되는지 확인한다.
 *
 * 다른 테스트와 섞이지 않도록 별도 스키마(legacy_prod)에서 수행한다.
 */
class FlywayBaselineExistingDbIT extends IntegrationTestSupport {

    private static final String SCHEMA = "legacy_prod";

    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;

    @Test
    void 기존_테이블이_있는_DB는_V1을_건너뛰고_V2부터_적용하며_데이터를_보존한다() throws Exception {
        // given: 운영처럼 테이블과 데이터가 이미 있는 스키마 (Flyway 기록 없음)
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
        jdbc.execute("create schema " + SCHEMA);
        String v1 = StreamUtils.copyToString(
                new ClassPathResource("db/migration/V1__baseline.sql").getInputStream(), StandardCharsets.UTF_8);
        // 커넥션 풀 때문에 같은 연결에서 실행되도록 한 번에 보낸다
        jdbc.execute("set search_path to " + SCHEMA + ";\n" + v1
                + ";\ninsert into user_info (nickname) values ('existing-user');\nset search_path to public;");

        // when: 운영 설정과 같은 옵션으로 migrate
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .locations("classpath:db/migration", "classpath:db/callback")
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .load();
        var result = flyway.migrate();

        // then
        MigrationInfo[] applied = flyway.info().applied();
        assertThat(applied[0].getVersion().getVersion()).isEqualTo("1");
        assertThat(applied[0].getState()).isEqualTo(MigrationState.BASELINE);
        assertThat(Arrays.stream(applied).map(m -> m.getVersion().getVersion())).contains("2", "3");
        assertThat(result.migrationsExecuted).isEqualTo(applied.length - 1); // V1(baseline) 제외 전부 실행

        Integer users = jdbc.queryForObject("select count(*) from " + SCHEMA + ".user_info", Integer.class);
        assertThat(users).isEqualTo(1);

        assertThat(jdbc.queryForObject("select count(*) from pg_constraint where contype = 'f' and connamespace = ?::regnamespace",
                Integer.class, SCHEMA)).isZero();

        Boolean historyRls = jdbc.queryForObject("""
                select c.relrowsecurity from pg_class c join pg_namespace n on n.oid = c.relnamespace
                where n.nspname = ? and c.relname = 'flyway_schema_history'
                """, Boolean.class, SCHEMA);
        assertThat(historyRls).isTrue();

        jdbc.execute("drop schema " + SCHEMA + " cascade");
    }
}
