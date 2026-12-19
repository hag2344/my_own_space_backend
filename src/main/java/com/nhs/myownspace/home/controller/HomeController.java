package com.nhs.myownspace.home.controller;

import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.home.dto.HomeSummaryResponseDto;
import com.nhs.myownspace.home.service.HomeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/home")
@RequiredArgsConstructor
public class HomeController {

    private final HomeService homeService;

    /** 홈 화면 요약 (오늘 일정/일기, 최신 추억/독서기록) */
    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<HomeSummaryResponseDto>> summary(
            @AuthenticationPrincipal LoginUser user
    ) {
        return ResponseEntity.ok(ApiResponse.ok(homeService.getSummary(user.userId())));
    }
}
