package com.nhs.myownspace.repository;

import com.nhs.myownspace.support.IntegrationTestSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V5: 예전 규칙(종료일 +1일)으로 저장된 하루종일 일정을 보정하는 마이그레이션 검증.
 * 별도 DB 에 V4 까지 적용 → 옛 데이터 입력 → 나머지 적용 순서로 운영 상황을 재현한다.
 */
class ScheduleAllDayDataFixIT extends IntegrationTestSupport {

    @Autowired JdbcTemplate mainDb;

    @Test
    void 하루_길게_저장된_하루종일_일정만_하루_줄인다() {
        mainDb.execute("create database schedule_fix");
        var ds = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/schedule_fix"),
                POSTGRES.getUsername(), POSTGRES.getPassword());
        var jdbc = new JdbcTemplate(ds);

        flyway(ds, "4").migrate();
        jdbc.update("insert into user_info (id, nickname) values (1, 'me')");
        insert(jdbc, "하루", true, "2026-12-16 00:00", "2026-12-17 23:59");
        insert(jdbc, "월말 사흘", true, "2026-12-30 00:00", "2027-01-02 23:59");
        insert(jdbc, "이미 정상", true, "2026-12-16 00:00", "2026-12-16 23:59");
        insert(jdbc, "종료일 없음", true, "2026-12-16 00:00", null);
        insert(jdbc, "시간 일정", false, "2026-12-16 22:00", "2026-12-17 02:00");

        flyway(ds, "latest").migrate();

        assertThat(end(jdbc, "하루")).isEqualTo("2026-12-16 23:59");
        assertThat(end(jdbc, "월말 사흘")).isEqualTo("2027-01-01 23:59");
        assertThat(end(jdbc, "이미 정상")).isEqualTo("2026-12-16 23:59");
        assertThat(end(jdbc, "종료일 없음")).isNull();
        assertThat(end(jdbc, "시간 일정")).isEqualTo("2026-12-17 02:00");
    }

    private static Flyway flyway(DriverManagerDataSource ds, String target) {
        return Flyway.configure().dataSource(ds)
                .locations("classpath:db/migration", "classpath:db/callback")
                .target(target).load();
    }

    private static void insert(JdbcTemplate jdbc, String title, boolean allDay, String start, String end) {
        jdbc.update("""
                insert into schedule (user_id, title, all_day, start_date, end_date)
                values (1, ?, ?, ?::timestamp, ?::timestamp)
                """, title, allDay, start, end);
    }

    private static String end(JdbcTemplate jdbc, String title) {
        return jdbc.queryForObject(
                "select to_char(end_date, 'YYYY-MM-DD HH24:MI') from schedule where title = ?", String.class, title);
    }
}
