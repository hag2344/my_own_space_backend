package com.nhs.myownspace.user.controller;

import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.user.dto.UserResponseDto;
import com.nhs.myownspace.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /** 내 정보 조회 */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserResponseDto>> getMyInfo(@AuthenticationPrincipal LoginUser user) {
        return ResponseEntity.ok(ApiResponse.ok(userService.getMyInfo(user.userId())));
    }
}
