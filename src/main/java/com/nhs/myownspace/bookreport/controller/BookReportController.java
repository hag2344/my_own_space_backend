package com.nhs.myownspace.bookreport.controller;

import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.bookreport.dto.BookReportRequestDto;
import com.nhs.myownspace.bookreport.dto.BookReportResponseDto;
import com.nhs.myownspace.bookreport.service.BookReportService;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.global.dto.PagingResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bookreport")
@RequiredArgsConstructor
public class BookReportController {

    private final BookReportService bookReportService;

    /** 독서 기록 목록 (내 독서 기록) */
    @GetMapping
    public ResponseEntity<ApiResponse<PagingResponse<BookReportResponseDto>>> list(
            @AuthenticationPrincipal LoginUser user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(value = "q", required = false) String q
    ) {
        var res = bookReportService.getBookReports(user.userId(), page, size, q);
        return ResponseEntity.ok(ApiResponse.ok(PagingResponse.of(res)));
    }

    /** 독서 기록 단건 조회 */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<BookReportResponseDto>> detail(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(bookReportService.getBookReport(user.userId(), id)));
    }

    /** 독서 기록 생성 */
    @PostMapping
    public ResponseEntity<ApiResponse<BookReportResponseDto>> create(
            @AuthenticationPrincipal LoginUser user,
            @Valid @RequestBody BookReportRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(bookReportService.create(user.userId(), req)));
    }

    /** 독서 기록 수정 */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<BookReportResponseDto>> update(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id,
            @Valid @RequestBody BookReportRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(bookReportService.update(user.userId(), id, req)));
    }

    /** 독서 기록 삭제 */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
    ) {
        bookReportService.delete(user.userId(), id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
