package com.nhs.myownspace.schedule.service;

import com.nhs.myownspace.global.exception.BadRequestException;
import com.nhs.myownspace.global.exception.NotFoundException;
import com.nhs.myownspace.schedule.dto.ScheduleMapper;
import com.nhs.myownspace.schedule.dto.ScheduleRequestDto;
import com.nhs.myownspace.schedule.dto.ScheduleResponseDto;
import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.schedule.repository.ScheduleRepository;
import com.nhs.myownspace.user.service.MemberGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * 일정 서비스.
 * - 모든 메서드는 로그인 사용자 id(userId)를 받아 "본인 데이터"만 다룬다.
 * - 실패는 예외로 알린다 (GlobalExceptionHandler 가 상태 코드로 변환).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ScheduleService {

    private final ScheduleRepository scheduleRepository;
    private final MemberGuard memberGuard;

    /** 내 일정 전체 조회 */
    public List<ScheduleResponseDto> getMySchedules(Long userId) {
        return scheduleRepository.findByUser_Id(userId).stream()
                .map(ScheduleMapper::responseDto)
                .toList();
    }

    /** 기간(from ~ to, 양 끝 날짜 포함)과 겹치는 내 일정 조회 */
    public List<ScheduleResponseDto> getMySchedules(Long userId, LocalDate from, LocalDate to) {
        if (from == null && to == null) return getMySchedules(userId);
        if (from == null || to == null || to.isBefore(from)) {
            throw new BadRequestException("조회 기간이 올바르지 않습니다.");
        }
        return scheduleRepository.findOverlapping(userId, from.atStartOfDay(), to.plusDays(1).atStartOfDay()).stream()
                .map(ScheduleMapper::responseDto)
                .toList();
    }

    /** 일정 생성 */
    @Transactional
    public ScheduleResponseDto create(Long userId, ScheduleRequestDto req) {
        memberGuard.requireCanCreate(userId, Schedule.class, req.getDescription());
        Schedule schedule = ScheduleMapper.createEntity(req, userId);
        requireValidPeriod(schedule);
        return ScheduleMapper.responseDto(scheduleRepository.save(schedule));
    }

    /** 일정 수정 */
    @Transactional
    public ScheduleResponseDto update(Long userId, Long id, ScheduleRequestDto req) {
        memberGuard.requireCanUpdate(userId, req.getDescription());
        Schedule schedule = findMine(userId, id);
        ScheduleMapper.updateEntity(schedule, req);
        requireValidPeriod(schedule); // 예외가 나면 롤백되어 변경이 저장되지 않는다
        return ScheduleMapper.responseDto(schedule);
    }

    /** 일정 삭제 */
    @Transactional
    public void delete(Long userId, Long id) {
        scheduleRepository.delete(findMine(userId, id));
    }

    private static void requireValidPeriod(Schedule schedule) {
        if (schedule.getEndDate().isBefore(schedule.getStartDate())) {
            throw new BadRequestException("종료일은 시작일보다 빠를 수 없습니다.");
        }
    }

    /** 본인 일정이 아니면(또는 없으면) 404 — 남의 데이터 존재 여부도 노출하지 않음 */
    private Schedule findMine(Long userId, Long id) {
        return scheduleRepository.findByIdAndUser_Id(id, userId)
                .orElseThrow(() -> new NotFoundException("일정을 찾을 수 없습니다."));
    }
}
