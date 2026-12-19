package com.nhs.myownspace.home;

import com.nhs.myownspace.diary.entity.Diary;
import com.nhs.myownspace.diary.repository.DiaryRepository;
import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.schedule.repository.ScheduleRepository;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 홈 화면의 "오늘"은 서버 시간대(Render = UTC)가 아니라 한국 시간 기준이어야 한다.
 *
 * 고정 시각: 2030-01-01 01:00 KST  (= 2029-12-31 16:00 UTC)
 * → 한국 기준 오늘은 2030-01-01, UTC 기준이면 아직 2029-12-31.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestAuth.class, HomeTimeZoneTest.FixedClockConfig.class})
@Transactional
class HomeTimeZoneTest {

    static final ZoneId KST = ZoneId.of("Asia/Seoul");
    static final ZonedDateTime NOW = ZonedDateTime.of(2030, 1, 1, 1, 0, 0, 0, KST);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), KST);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired ScheduleRepository scheduleRepository;
    @Autowired DiaryRepository diaryRepository;

    @Test
    void 한국_새벽에도_오늘_일정과_오늘_일기를_한국_날짜로_찾는다() throws Exception {
        User me = auth.createUser("me");
        LocalDate todayKst = LocalDate.of(2030, 1, 1);

        scheduleRepository.save(Schedule.builder().user(me).title("오늘 9시 회의")
                .startDate(todayKst.atTime(9, 0)).endDate(todayKst.atTime(10, 0)).build());
        scheduleRepository.save(Schedule.builder().user(me).title("어제 일정")
                .startDate(todayKst.minusDays(1).atTime(9, 0)).endDate(todayKst.minusDays(1).atTime(10, 0)).build());
        diaryRepository.save(Diary.builder().user(me).title("새해 일기")
                .todayDate(todayKst).content("c").build());

        mvc.perform(get("/api/home/summary").cookie(auth.accessCookie(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.todayScheduleCount").value(1))
                .andExpect(jsonPath("$.data.todaySchedules[0].title").value("오늘 9시 회의"))
                .andExpect(jsonPath("$.data.todayDiary.title").value("새해 일기"));
    }

    @Test
    void 어제_하루종일_일정은_오늘_일정에_보이지_않는다() throws Exception {
        User me = auth.createUser("me");
        for (String day : new String[]{"2029-12-31", "2030-01-01"}) {
            mvc.perform(post("/api/schedule").cookie(auth.accessCookie(me))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"%s 휴가","startDate":"%s","endDate":"%s","allDay":true}
                                    """.formatted(day, day, day)))
                    .andExpect(status().isOk());
        }

        mvc.perform(get("/api/home/summary").cookie(auth.accessCookie(me)))
                .andExpect(jsonPath("$.data.todayScheduleCount").value(1))
                .andExpect(jsonPath("$.data.todaySchedules[0].title").value("2030-01-01 휴가"));
    }
}
