package com.nhs.myownspace.auth.service;

import com.nhs.myownspace.auth.entity.RefreshToken;
import com.nhs.myownspace.auth.repository.RefreshTokenRepository;
import com.nhs.myownspace.global.exception.UnauthorizedException;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.repository.UserRepository;
import com.nhs.myownspace.user.service.MemberGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;

/**
 * refresh 토큰 발급·교체·폐기.
 * - 발급: jti 해시를 DB에 저장
 * - 교체(rotation): refresh 할 때마다 옛 토큰을 폐기하고 새 access + refresh 를 발급
 * - 재사용 감지: 이미 폐기된 토큰이 다시 오면 탈취로 보고 그 사용자의 refresh 토큰을 모두 폐기
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final JwtService jwtService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final MemberGuard memberGuard;
    private final Clock clock;

    public record TokenPair(String accessToken, String refreshToken) {}

    /** 로그인 성공 시: access + refresh 발급 */
    @Transactional
    public TokenPair issue(Long userId) {
        memberGuard.requireMember(userId);
        Instant now = clock.instant();
        refreshTokenRepository.deleteExpiredByUserId(userId, now);

        User user = userRepository.getReferenceById(userId);
        JwtService.IssuedRefreshToken refresh = jwtService.createRefreshToken(String.valueOf(userId));
        refreshTokenRepository.save(RefreshToken.builder()
                .user(user)
                .tokenHash(hash(refresh.jti()))
                .expiresAt(refresh.expiresAt())
                .createdAt(now)
                .build());

        return new TokenPair(jwtService.createAccessToken(String.valueOf(userId)), refresh.token());
    }

    /**
     * refresh 토큰으로 새 토큰 쌍 발급. 실패하면 UnauthorizedException.
     * noRollbackFor: 재사용 감지 시 "전부 폐기"는 예외를 던져도 커밋되어야 한다.
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public TokenPair rotate(String refreshToken) {
        JwtService.RefreshClaims claims = jwtService.parseRefreshToken(refreshToken)
                .orElseThrow(() -> new UnauthorizedException("invalid or expired refresh token"));

        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash(claims.jti()))
                .orElseThrow(() -> new UnauthorizedException("invalid or expired refresh token"));

        Long userId = stored.getUser().getId();
        if (!String.valueOf(userId).equals(claims.userId())) {
            throw new UnauthorizedException("invalid or expired refresh token");
        }

        memberGuard.requireMember(userId); // 토큰보다 회원을 먼저 잠근다 (탈퇴와 같은 순서)
        Instant now = clock.instant();
        if (stored.isRevoked() || refreshTokenRepository.revokeIfActive(stored.getId(), now) == 0) {
            int revoked = refreshTokenRepository.revokeAllByUserId(userId, now);
            log.warn("폐기된 refresh 토큰 재사용 감지 - userId: {}, 함께 폐기한 토큰 수: {}", userId, revoked);
            throw new UnauthorizedException("refresh token reuse detected");
        }

        return issue(userId);
    }

    /** 로그아웃: 해당 refresh 토큰 폐기 (유효하지 않은 토큰이면 조용히 무시) */
    @Transactional
    public void revoke(String refreshToken) {
        jwtService.parseRefreshToken(refreshToken)
                .flatMap(c -> refreshTokenRepository.findByTokenHash(hash(c.jti())))
                .ifPresent(t -> t.revoke(clock.instant()));
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
