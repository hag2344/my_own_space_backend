package com.nhs.myownspace.user.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserResponseDto {

    private String nickname;
    private String profileImage;

    /** 테스트 계정이 지워지는 시각. 일반 회원은 내려가지 않는다 */
    private Instant demoExpiresAt;
}
