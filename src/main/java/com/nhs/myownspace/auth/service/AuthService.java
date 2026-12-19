package com.nhs.myownspace.auth.service;

import com.nhs.myownspace.auth.dto.AuthResult;
import com.nhs.myownspace.auth.dto.KakaoUserInfoDto;
import com.nhs.myownspace.user.*;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.entity.UserOauth;
import com.nhs.myownspace.user.repository.UserOauthRepository;
import com.nhs.myownspace.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final KakaoService kakaoService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final UserRepository userRepository;
    private final UserOauthRepository userOauthRepository;

    /**
     * 카카오 로그인 처리
     */
    @Transactional
    public AuthResult loginWithKakao(String code) {

        // 1. 카카오 사용자 정보 조회
        KakaoUserInfoDto kakaoInfo = kakaoService.getUserInfoFromCode(code);
        if (kakaoInfo == null) {
            return AuthResult.fail("카카오 사용자 정보 조회 실패");
        }

        log.info("카카오 사용자 정보 조회 성공 - kakaoId: {}", kakaoInfo.getProviderId());

        String providerId = kakaoInfo.getProviderId();
        String nickname = kakaoInfo.getNickname();
        String profileImage = kakaoInfo.getProfileImage();

        // 2. DB 조회 or 자동 회원가입
        User user = userOauthRepository.findByProviderAndProviderId(Provider.KAKAO, providerId)
                .map(UserOauth::getUser)
                .orElseGet(() -> {
                    User newUser = User.builder()
                            .nickname(nickname)
                            .profileImage(profileImage)
                            .build();
                    userRepository.save(newUser);

                    userOauthRepository.save(
                            UserOauth.builder()
                                    .user(newUser)
                                    .provider(Provider.KAKAO)
                                    .providerId(providerId)
                                    .build()
                    );

                    return newUser;
                });

        //프로필 최신화
        boolean modified = false;

        if (!Objects.equals(user.getNickname(), nickname)) {
            user.setNickname(nickname);
            modified = true;
        }
        if (!Objects.equals(user.getProfileImage(), profileImage)) {
            user.setProfileImage(profileImage);
            modified = true;
        }
        if (modified) {
            userRepository.save(user);
            log.info("기존 사용자 정보 업데이트 완료");
        }

        // 3. JWT 생성 (refresh 토큰은 DB에 기록)
        RefreshTokenService.TokenPair tokens = refreshTokenService.issue(user.getId());

        return AuthResult.success(tokens.accessToken(), tokens.refreshToken());
    }

    /**
     * access 토큰 유효 여부 확인
     */
    public boolean isValidToken(String token) {
        return jwtService.validateAccessToken(token);
    }

    /**
     * refresh 토큰 교체: 새 access + refresh 발급 (실패 시 UnauthorizedException)
     */
    public RefreshTokenService.TokenPair refreshToken(String refreshToken) {
        return refreshTokenService.rotate(refreshToken);
    }

    /**
     * 로그아웃: refresh 토큰 폐기
     */
    public void logout(String refreshToken) {
        refreshTokenService.revoke(refreshToken);
    }

}
