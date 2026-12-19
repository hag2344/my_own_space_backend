package com.nhs.myownspace.support;

import com.nhs.myownspace.auth.service.JwtService;
import com.nhs.myownspace.auth.service.RefreshTokenService;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.springframework.boot.test.context.TestComponent;

/**
 * 테스트에서 "로그인한 사용자"를 만들기 위한 도우미.
 * 실제 운영과 같은 경로(쿠키 token → JwtAuthenticationFilter)로 인증되도록
 * 진짜 JwtService로 토큰을 발급해서 쿠키로 넣는다.
 */
@TestComponent
public class TestAuth {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    public TestAuth(UserRepository userRepository, JwtService jwtService, RefreshTokenService refreshTokenService) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
    }

    public User createUser(String nickname) {
        return userRepository.save(User.builder().nickname(nickname).build());
    }

    /** access token 쿠키 (이름: token) */
    public Cookie accessCookie(User user) {
        return new Cookie("token", jwtService.createAccessToken(String.valueOf(user.getId())));
    }

    /** refresh token 쿠키 (이름: refresh_token). 운영과 같이 DB에 기록된 토큰 */
    public Cookie refreshCookie(User user) {
        return new Cookie("refresh_token", refreshTokenService.issue(user.getId()).refreshToken());
    }
}
