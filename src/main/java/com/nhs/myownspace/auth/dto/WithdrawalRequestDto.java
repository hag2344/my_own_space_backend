package com.nhs.myownspace.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 탈퇴를 위해 카카오에 다시 로그인하고 받은 값 */
public record WithdrawalRequestDto(
        @NotBlank(message = "카카오 확인 값이 없습니다.") String code,
        String state
) {}
