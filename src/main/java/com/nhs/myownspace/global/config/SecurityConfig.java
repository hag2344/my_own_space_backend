package com.nhs.myownspace.global.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nhs.myownspace.auth.filter.JwtAuthenticationFilter;
import com.nhs.myownspace.global.dto.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Slf4j
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ObjectMapper objectMapper;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter, ObjectMapper objectMapper) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // CSRF 토큰은 쓰지 않는다. 쿠키 SameSite=Lax + 허용하지 않은 Origin 을 CORS 필터가 403 으로 거부
                // (CrossSiteRequestTest 로 확인)
                .csrf(csrf -> csrf.disable())
                // WebConfig의 CORS 설정을 Security에서도 활성화
                .cors(cors -> {})
                .authorizeHttpRequests(auth -> auth
                        // 탈퇴는 /api/auth/** 아래에 있지만 로그인이 필요하다 (먼저 적은 규칙이 적용됨)
                        .requestMatchers("/api/auth/kakao/withdraw").authenticated()
                        // 인증 없이 접근 가능한 경로
                        .requestMatchers(
                                "/api/auth/**",
                                "/api/oauth/**",
                                "/api/cron/**",
                                "/api/health",
                                "/error"
                        ).permitAll()
                        // 나머지는 인증 필요
                        .anyRequest().authenticated()
                )
                // 인증/인가 실패도 공통 응답 형식(JSON)으로
                .exceptionHandling(ex -> ex
                        // 로그인 안 함 / 토큰 만료 → 401 (프론트는 이때 토큰 재발급을 시도)
                        .authenticationEntryPoint((req, res, e) ->
                                writeError(res, HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."))
                        // 로그인은 했지만 권한 없음 → 403
                        .accessDeniedHandler((req, res, e) ->
                                writeError(res, HttpStatus.FORBIDDEN, "접근 권한이 없습니다."))
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                // 기본 로그인/세션 기능 비활성화
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .logout(logout -> logout.disable());

        return http.build();
    }

    private void writeError(HttpServletResponse res, HttpStatus status, String message) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(res.getWriter(), ApiResponse.error(message));
    }
}
