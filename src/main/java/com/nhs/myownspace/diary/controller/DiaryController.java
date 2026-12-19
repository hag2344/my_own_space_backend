package com.nhs.myownspace.diary.controller;

import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.diary.dto.DiaryRequestDto;
import com.nhs.myownspace.diary.dto.DiaryResponseDto;
import com.nhs.myownspace.diary.service.DiaryService;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.global.dto.PagingResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/diary")
@RequiredArgsConstructor
public class DiaryController {

    private final DiaryService diaryService;

    /** 일기 목록 (내 일기) */
    @GetMapping
    public ResponseEntity<ApiResponse<PagingResponse<DiaryResponseDto>>> getDiaries(
            @AuthenticationPrincipal LoginUser user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String q
    ) {
        var diaries = diaryService.getMyDiaries(user.userId(), page, size, q);
        return ResponseEntity.ok(ApiResponse.ok(PagingResponse.of(diaries)));
    }

    /** 일기 단건 조회 */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<DiaryResponseDto>> getDiary(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(diaryService.getMyDiary(user.userId(), id)));
    }

    /** 일기 생성 */
    @PostMapping
    public ResponseEntity<ApiResponse<DiaryResponseDto>> create(
            @AuthenticationPrincipal LoginUser user,
            @Valid @RequestBody DiaryRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(diaryService.create(user.userId(), req)));
    }

    /** 일기 수정 */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<DiaryResponseDto>> update(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id,
            @Valid @RequestBody DiaryRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(diaryService.update(user.userId(), id, req)));
    }

    /** 일기 삭제 */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
    ) {
        diaryService.delete(user.userId(), id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
