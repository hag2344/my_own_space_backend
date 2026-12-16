package com.nhs.myownspace.auth.service;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * JwtService 단위 테스트 (Spring 컨텍스트 없이 빠르게 실행).
 */
class JwtServiceTest {

    private static final String SECRET = "test-only-jwt-secret-key-0123456789abcdef";
    private static final String OTHER_SECRET = "another-secret-key-for-negative-tests-xyz";

    private final JwtService jwtService = new JwtService(SECRET);

    @Nested
    @DisplayName("현재 동작")
    class CurrentBehavior {

        @Test
        void access_토큰을_발급하면_검증되고_userId를_꺼낼_수_있다() {
            String token = jwtService.createAccessToken("42");

            assertThat(jwtService.validateJwt(token)).isTrue();
            assertThat(jwtService.extractUserId(token)).isEqualTo("42");
        }

        @Test
        void 다른_키로_서명된_토큰은_거부한다() {
            String forged = new JwtService(OTHER_SECRET).createAccessToken("42");

            assertThat(jwtService.validateJwt(forged)).isFalse();
            assertThat(jwtService.extractUserId(forged)).isNull();
        }

        @Test
        void 만료된_토큰은_거부한다() {
            String expired = Jwts.builder()
                    .setSubject("42")
                    .setIssuedAt(new Date(System.currentTimeMillis() - 7_200_000))
                    .setExpiration(new Date(System.currentTimeMillis() - 3_600_000))
                    .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
                    .compact();

            assertThat(jwtService.validateJwt(expired)).isFalse();
        }

        @Test
        void 변조되거나_비어있는_토큰은_거부한다() {
            String token = jwtService.createAccessToken("42");
            String tampered = token.substring(0, token.length() - 2) + "xx";

            assertThat(jwtService.validateJwt(tampered)).isFalse();
            assertThat(jwtService.validateJwt("")).isFalse();
            assertThat(jwtService.validateJwt(null)).isFalse();
        }
    }

    /**
     * TDD 대기 테스트: 인증 강화 작업(feature/auth-hardening)에서 @Disabled를 지우고 RED → GREEN.
     */
    @Nested
    @DisplayName("개선 목표 (auth-hardening)")
    class Target {

        @Test
        @Disabled("auth-hardening: 토큰 종류(typ) 클레임 도입 후 활성화")
        void refresh_토큰은_access_토큰으로_검증되면_안_된다() {
            String refresh = jwtService.createRefreshToken("42");

            // 목표: access 검증 API는 typ=access 인 토큰만 통과시킨다
            assertThat(jwtService.validateJwt(refresh)).isFalse();
        }
    }
}
