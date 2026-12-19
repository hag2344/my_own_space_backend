package com.nhs.myownspace.schedule.repository;

import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.user.Provider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {
    List<Schedule> findByUser_Id(Long userId);

    /** [from, toExclusive) 와 겹치는 일정. 종료일이 없는 옛 일정은 시작 시각으로 판단한다 */
    @Query("""
        select s
        from Schedule s
        where s.user.id = :userId
          and s.startDate < :toExclusive
          and coalesce(s.endDate, s.startDate) >= :from
        order by s.startDate asc
    """)
    List<Schedule> findOverlapping(
            @Param("userId") Long userId,
            @Param("from") LocalDateTime from,
            @Param("toExclusive") LocalDateTime toExclusive
    );

    Optional<Schedule> findByIdAndUser_Id(Long id, Long userId);

    @Query("""
        select count(s)
        from Schedule s
        where s.user.Id = :userId
          and s.startDate <= :endOfDay
          and s.endDate >= :startOfDay
    """)
    int countOverlappingDay(
            @Param("userId") Long userId,
            @Param("startOfDay") LocalDateTime startOfDay,
            @Param("endOfDay") LocalDateTime endOfDay
    );

    @Query("""
        select s
        from Schedule s
        where s.user.Id = :userId
          and s.startDate <= :endOfDay
          and s.endDate >= :startOfDay
        order by s.startDate asc
    """)
    List<Schedule> findTodayTop3(
            @Param("userId") Long userId,
            @Param("startOfDay") LocalDateTime startOfDay,
            @Param("endOfDay") LocalDateTime endOfDay,
            Pageable pageable
    );
}