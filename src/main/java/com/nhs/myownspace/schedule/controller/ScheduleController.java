package com.nhs.myownspace.schedule.controller;

import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.schedule.dto.ScheduleRequestDto;
import com.nhs.myownspace.schedule.dto.ScheduleResponseDto;
import com.nhs.myownspace.schedule.service.ScheduleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/schedule")
@RequiredArgsConstructor
public class ScheduleController {

    private final ScheduleService scheduleService;

    /** 내 일정 조회. from/to(양 끝 포함, yyyy-MM-dd)를 주면 그 기간과 겹치는 일정만, 없으면 전체 */
    @GetMapping
    public ResponseEntity<ApiResponse<List<ScheduleResponseDto>>> getSchedules(
            @AuthenticationPrincipal LoginUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.getMySchedules(user.userId(), from, to)));
    }

    /** 일정 생성 */
    @PostMapping
    public ResponseEntity<ApiResponse<ScheduleResponseDto>> create(
            @AuthenticationPrincipal LoginUser user,
            @Valid @RequestBody ScheduleRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.create(user.userId(), req)));
    }

    /** 일정 수정 */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ScheduleResponseDto>> update(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id,
            @Valid @RequestBody ScheduleRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.update(user.userId(), id, req)));
    }

    /** 일정 삭제 */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
    ) {
        scheduleService.delete(user.userId(), id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
