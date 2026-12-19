package com.nhs.myownspace.schedule;

import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.schedule.repository.ScheduleRepository;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 일정 API 의 날짜 규칙: 종료일은 항상 "포함"이다. (12/16 하루 = 12/16 ~ 12/16)
 * FullCalendar 의 "종료일 미포함" 규칙은 프론트 매퍼에서만 변환한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
@Transactional
class ScheduleDateRuleTest {

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired ScheduleRepository scheduleRepository;

    User me;
    Cookie token;

    @BeforeEach
    void setUp() {
        me = auth.createUser("me");
        token = auth.accessCookie(me);
    }

    private ResultActions create(String start, String end, boolean allDay) throws Exception {
        return mvc.perform(post("/api/schedule").cookie(token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"title":"일정","startDate":"%s","endDate":"%s","allDay":%s}
                        """.formatted(start, end, allDay)));
    }

    @Nested
    class 종료일_규칙 {

        @Test
        void 하루종일_일정은_보낸_종료일까지만_저장되고_날짜만_응답한다() throws Exception {
            create("2026-12-16", "2026-12-16", true)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.startDate").value("2026-12-16"))
                    .andExpect(jsonPath("$.data.endDate").value("2026-12-16"));

            Schedule saved = scheduleRepository.findByUser_Id(me.getId()).get(0);
            assertThat(saved.getStartDate()).isEqualTo(LocalDateTime.of(2026, 12, 16, 0, 0));
            assertThat(saved.getEndDate()).isEqualTo(LocalDateTime.of(2026, 12, 16, 23, 59));
        }

        @Test
        void 시간_일정은_시각까지_응답한다() throws Exception {
            create("2026-12-16T09:00", "2026-12-16T10:30", false)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.startDate").value("2026-12-16T09:00"))
                    .andExpect(jsonPath("$.data.endDate").value("2026-12-16T10:30"));
        }

        @Test
        void 종료가_시작보다_빠르면_400() throws Exception {
            create("2026-12-16", "2026-12-15", true).andExpect(status().isBadRequest());
            create("2026-12-16T10:00", "2026-12-16T09:00", false).andExpect(status().isBadRequest());
        }
    }

    @Nested
    class 범위_조회 {

        private void save(User user, String title, LocalDateTime start, LocalDateTime end) {
            scheduleRepository.save(Schedule.builder().user(user).title(title).startDate(start).endDate(end).build());
        }

        private LocalDateTime dec(int day, int hour) {
            return LocalDate.of(2026, 12, day).atTime(hour, 0);
        }

        @Test
        void 범위와_하루라도_겹치는_내_일정만_시작순으로_돌려준다() throws Exception {
            save(me, "범위 전날", dec(9, 9), dec(9, 23));
            save(me, "마지막 날 밤", dec(20, 23), dec(20, 23));
            save(me, "걸쳐 시작", dec(5, 9), dec(10, 1));
            save(me, "범위 전체를 덮음", dec(1, 0), dec(31, 0));
            save(me, "범위 다음날", dec(21, 0), dec(21, 1));
            save(auth.createUser("other"), "남의 일정", dec(15, 9), dec(15, 10));

            mvc.perform(get("/api/schedule").param("from", "2026-12-10").param("to", "2026-12-20").cookie(token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].title", contains("범위 전체를 덮음", "걸쳐 시작", "마지막 날 밤")));
        }

        @Test
        void 종료일이_없는_옛_일정은_시작일로_판단한다() throws Exception {
            save(me, "종료일 없음", dec(15, 9), null);
            save(me, "범위 밖", dec(1, 9), null);

            mvc.perform(get("/api/schedule").param("from", "2026-12-10").param("to", "2026-12-20").cookie(token))
                    .andExpect(jsonPath("$.data[*].title", containsInAnyOrder("종료일 없음")));
        }

        @Test
        void 범위를_안_주면_전체를_돌려준다() throws Exception {
            save(me, "a", dec(1, 9), dec(1, 10));
            save(me, "b", dec(30, 9), dec(30, 10));

            mvc.perform(get("/api/schedule").cookie(token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(2)));
        }

        @Test
        void 범위가_잘못되면_400() throws Exception {
            mvc.perform(get("/api/schedule").param("from", "2026-12-10").cookie(token))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/api/schedule").param("from", "2026-12-20").param("to", "2026-12-10").cookie(token))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/api/schedule").param("from", "abc").param("to", "2026-12-10").cookie(token))
                    .andExpect(status().isBadRequest());
        }
    }
}
