package com.nhs.myownspace.auth.service;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * JWT 발급·검증.
 * - 모든 토큰에 typ 클레임(access / refresh)을 넣어, 한 종류의 토큰을 다른 용도로 쓰지 못하게 한다.
 * - refresh 토큰에는 jti(고유 ID)를 넣어 DB에서 교체·폐기 여부를 추적한다.
 */
@Slf4j
@Service
public class JwtService {

    public static final Duration ACCESS_TTL = Duration.ofHours(1);
    public static final Duration REFRESH_TTL = Duration.ofDays(14);

    private static final String TYPE_CLAIM = "typ";
    private static final String ACCESS = "access";
    private static final String REFRESH = "refresh";

    private final Key key;

    public JwtService(@Value("${jwt.secret}") String secretKey) {
        this.key = Keys.hmacShaKeyFor(secretKey.getBytes(StandardCharsets.UTF_8));
    }

    /** refresh 토큰에서 꺼낸 정보 */
    public record RefreshClaims(String userId, String jti, Instant expiresAt) {}

    /** refresh 토큰 발급 결과 (DB 저장용 jti 포함) */
    public record IssuedRefreshToken(String token, String jti, Instant expiresAt) {}

    public String createAccessToken(String userId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .setSubject(userId)
                .claim(TYPE_CLAIM, ACCESS)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(now.plus(ACCESS_TTL)))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    public IssuedRefreshToken createRefreshToken(String userId) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(REFRESH_TTL);
        String jti = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .setSubject(userId)
                .setId(jti)
                .claim(TYPE_CLAIM, REFRESH)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(expiresAt))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
        return new IssuedRefreshToken(token, jti, expiresAt);
    }

    /** 서명·만료가 유효하고 typ=access 인 토큰만 true */
    public boolean validateAccessToken(String token) {
        return parse(token, ACCESS).isPresent();
    }

    /** access 토큰의 사용자 ID. 유효한 access 토큰이 아니면 null */
    public String extractUserId(String token) {
        return parse(token, ACCESS).map(Claims::getSubject).orElse(null);
    }

    /** 유효한 refresh 토큰(typ=refresh, jti 있음)이면 그 정보를 돌려준다 */
    public Optional<RefreshClaims> parseRefreshToken(String token) {
        return parse(token, REFRESH)
                .filter(c -> c.getId() != null && c.getSubject() != null)
                .map(c -> new RefreshClaims(c.getSubject(), c.getId(), c.getExpiration().toInstant()));
    }

    private Optional<Claims> parse(String token, String expectedType) {
        if (token == null || token.isBlank()) return Optional.empty();
        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
            if (!expectedType.equals(claims.get(TYPE_CLAIM, String.class))) {
                log.warn("JWT 종류 불일치: expected={}", expectedType);
                return Optional.empty();
            }
            return Optional.of(claims);
        } catch (ExpiredJwtException e) {
            log.debug("JWT 만료됨");
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("JWT 검증 실패: {}", e.getMessage());
        }
        return Optional.empty();
    }
}
