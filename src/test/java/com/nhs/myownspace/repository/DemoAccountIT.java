package com.nhs.myownspace.repository;

import com.nhs.myownspace.auth.service.DemoAccountService;
import com.nhs.myownspace.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** 테스트 계정의 생성, 이어 쓰기, 만료 삭제를 실제 PostgreSQL 에서 확인 */
class DemoAccountIT extends IntegrationTestSupport {

    @Autowired DemoAccountService demoAccountService;
    @Autowired JdbcTemplate jdbc;

    private int count(String sql) {
        return jdbc.queryForObject("select count(*) from " + sql, Integer.class);
    }

    @Test
    void 만들고_이어_쓰고_기간이_지나면_데이터까지_지운다() {
        int diaries = count("diary");
        var first = demoAccountService.login(null);
        var again = demoAccountService.login(first.key());

        assertThat(again.key()).isEqualTo(first.key());
        assertThat(count("user_info where demo_expires_at is not null")).isEqualTo(1);
        assertThat(count("diary")).isGreaterThan(diaries);

        jdbc.update("update user_info set demo_expires_at = now() - interval '1 minute' where demo_expires_at is not null");
        assertThat(demoAccountService.deleteExpired()).isEqualTo(1);
        assertThat(count("user_info where demo_expires_at is not null")).isZero();
        assertThat(count("diary")).isEqualTo(diaries);
    }
}
