package com.nhs.myownspace.global.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DateFormatUtilTest {

    @Test
    void 하루종일_시작은_00시_종료는_23시59분으로_고정된다() {
        assertThat(DateFormatUtil.toDateTime("2026-12-16", true, false))
                .isEqualTo(LocalDateTime.of(2026, 12, 16, 0, 0));
        assertThat(DateFormatUtil.toDateTime("2026-12-16", true, true))
                .isEqualTo(LocalDateTime.of(2026, 12, 16, 23, 59));
    }

    @Test
    void 시간_일정은_그대로_파싱된다() {
        assertThat(DateFormatUtil.toDateTime("2026-12-16T14:30", false, false))
                .isEqualTo(LocalDateTime.of(2026, 12, 16, 14, 30));
    }

    @Test
    void 빈_값은_null을_반환한다() {
        assertThat(DateFormatUtil.toDateTime("", false, false)).isNull();
        assertThat(DateFormatUtil.toDate(null)).isNull();
        assertThat(DateFormatUtil.toTime("")).isNull();
    }

    @Test
    void 날짜와_시간을_파싱한다() {
        assertThat(DateFormatUtil.toDate("2026-12-16")).isEqualTo(LocalDate.of(2026, 12, 16));
        assertThat(DateFormatUtil.toTime("07:05")).isEqualTo(LocalTime.of(7, 5));
    }

    /** 현재 동작: 잘못된 형식이면 예외 → 서비스가 500으로 바꿔버림 (quick-wins에서 400으로 개선 예정) */
    @Test
    void 잘못된_형식은_DateTimeParseException을_던진다() {
        assertThatThrownBy(() -> DateFormatUtil.toDate("2026/12/16"))
                .isInstanceOf(DateTimeParseException.class);
    }
}
