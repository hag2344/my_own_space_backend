package com.nhs.myownspace.schedule.dto;

import com.nhs.myownspace.global.util.DateFormatUtil;
import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.user.entity.User;

/**
 * 날짜 규칙: API 와 DB 모두 종료일은 "포함"이다. (12/16 하루 일정 = 12/16 ~ 12/16)
 * - 하루종일: API 는 날짜만("2026-12-16"), DB 는 00:00 ~ 23:59
 * - FullCalendar 의 "종료일 미포함" 규칙은 프론트 매퍼에서만 변환한다
 */
public class ScheduleMapper {

    /**
     * Entity → Response DTO
     */
    public static ScheduleResponseDto responseDto(Schedule schedule) {
        if (schedule == null) return null;

        return ScheduleResponseDto.builder()
                .id(schedule.getId())
                .title(schedule.getTitle())
                .startDate(DateFormatUtil.toStr(schedule.getStartDate(), schedule.isAllDay()))
                .endDate(DateFormatUtil.toStr(schedule.getEndDate(), schedule.isAllDay()))
                .allDay(schedule.isAllDay())
                .location(schedule.getLocation())
                .color(schedule.getColor())
                .description(schedule.getDescription())
                .createdAt(schedule.getCreatedAt())
                .updatedAt(schedule.getUpdatedAt())
                .build();
    }

    /**
     * Request DTO → Entity (생성 시)
     */
    public static Schedule createEntity(ScheduleRequestDto req, Long userId) {
        if (req == null) return null;

        User userRef = User.builder()
                .id(userId)
                .build();

        return Schedule.builder()
                .user(userRef)
                .title(req.getTitle())
                .startDate(DateFormatUtil.toDateTime(req.getStartDate(), req.isAllDay(), false))
                .endDate(DateFormatUtil.toDateTime(req.getEndDate(), req.isAllDay(), true))
                .allDay(req.isAllDay())
                .location(req.getLocation())
                .color(req.getColor())
                .description(req.getDescription())
                .build();
    }

    /**
     * Request DTO → Entity 적용 (수정 시)
     */
    public static void updateEntity(Schedule schedule, ScheduleRequestDto req) {
        if (schedule == null || req == null) return;

        schedule.setTitle(req.getTitle());
        schedule.setStartDate(DateFormatUtil.toDateTime(req.getStartDate(), req.isAllDay(), false));
        schedule.setEndDate(DateFormatUtil.toDateTime(req.getEndDate(), req.isAllDay(), true));
        schedule.setAllDay(req.isAllDay());
        schedule.setLocation(req.getLocation());
        schedule.setColor(req.getColor());
        schedule.setDescription(req.getDescription());
    }
}