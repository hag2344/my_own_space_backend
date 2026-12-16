package com.nhs.myownspace.mymemory.controller;

import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.global.dto.PagingResponse;
import com.nhs.myownspace.mymemory.dto.MyMemoryRequestDto;
import com.nhs.myownspace.mymemory.dto.MyMemoryResponseDto;
import com.nhs.myownspace.mymemory.service.MyMemoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/mymemory")
@RequiredArgsConstructor
public class MyMemoryController {

    private final MyMemoryService myMemoryService;

    /** 내 추억 목록 */
    @GetMapping
    public ResponseEntity<ApiResponse<PagingResponse<MyMemoryResponseDto>>> list(
            @AuthenticationPrincipal LoginUser user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(value = "q", required = false) String q
    ) {
        var res = myMemoryService.getMyMemories(user.userId(), page, size, q);
        return ResponseEntity.ok(ApiResponse.ok(PagingResponse.of(res)));
    }

    /** 내 추억 단건 조회 */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<MyMemoryResponseDto>> detail(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(myMemoryService.getMyMemory(user.userId(), id)));
    }

    /** 내 추억 생성 */
    @PostMapping
    public ResponseEntity<ApiResponse<MyMemoryResponseDto>> create(
            @AuthenticationPrincipal LoginUser user,
            @Valid @RequestBody MyMemoryRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(myMemoryService.create(user.userId(), req)));
    }

    /** 내 추억 수정 */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<MyMemoryResponseDto>> update(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id,
            @Valid @RequestBody MyMemoryRequestDto req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(myMemoryService.update(user.userId(), id, req)));
    }

    /** 내 추억 삭제 */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
    ) {
        myMemoryService.delete(user.userId(), id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
