package com.nhs.myownspace.repository;

import com.nhs.myownspace.mymemory.entity.MyMemory;
import com.nhs.myownspace.mymemory.repository.MyMemoryRepository;
import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.schedule.repository.ScheduleRepository;
import com.nhs.myownspace.support.IntegrationTestSupport;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 PostgreSQL에서만 의미 있는 쿼리 검증 (JPQL → PostgreSQL SQL 변환, TEXT 컬럼 LIKE 등).
 * 실행: ./gradlew integrationTest  (Docker 필요)
 */
@Transactional
class PostgresRepositoryIT extends IntegrationTestSupport {

    @Autowired UserRepository userRepository;
    @Autowired MyMemoryRepository myMemoryRepository;
    @Autowired ScheduleRepository scheduleRepository;

    private User user(String name) {
        return userRepository.save(User.builder().nickname(name).build());
    }

    @Test
    void 추억_검색은_제목과_본문에서_대소문자_구분없이_찾고_다른_사용자_글은_제외한다() {
        User me = user("me");
        User other = user("other");
        myMemoryRepository.save(MyMemory.builder().user(me).title("Jeju Trip").contentHtml("<p>바다</p>").build());
        myMemoryRepository.save(MyMemory.builder().user(me).title("일상").contentHtml("<p>jeju 다시 가고 싶다</p>").build());
        myMemoryRepository.save(MyMemory.builder().user(other).title("Jeju").contentHtml("<p>남의 글</p>").build());

        var result = myMemoryRepository.searchByUser_IdAndKeyword(me.getId(), "JEJU", PageRequest.of(0, 10));

        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getContent()).allMatch(m -> m.getUser().getId().equals(me.getId()));
    }

    @Test
    void 오늘과_겹치는_일정만_센다() {
        User me = user("me");
        LocalDateTime dayStart = LocalDateTime.of(2026, 12, 16, 0, 0);
        LocalDateTime dayEnd = LocalDateTime.of(2026, 12, 16, 23, 59, 59);

        scheduleRepository.save(Schedule.builder().user(me).title("오늘")
                .startDate(dayStart.plusHours(9)).endDate(dayStart.plusHours(10)).build());
        scheduleRepository.save(Schedule.builder().user(me).title("어제부터 오늘까지")
                .startDate(dayStart.minusDays(1)).endDate(dayStart.plusHours(1)).build());
        scheduleRepository.save(Schedule.builder().user(me).title("어제")
                .startDate(dayStart.minusDays(1)).endDate(dayStart.minusHours(1)).build());

        assertThat(scheduleRepository.countOverlappingDay(me.getId(), dayStart, dayEnd)).isEqualTo(2);
    }
}
