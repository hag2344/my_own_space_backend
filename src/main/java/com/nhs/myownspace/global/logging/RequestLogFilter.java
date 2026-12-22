package com.nhs.myownspace.global.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 요청마다 번호를 붙이고 결과를 한 줄로 남긴다.
 * - 번호는 그 요청이 남기는 모든 로그와 응답 헤더(X-Request-Id)에 들어간다
 * - 밖에서 보낸 번호는 쓰지 않는다 (로그에 임의의 값을 넣을 수 없도록)
 * - 쿼리 문자열은 남기지 않는다 (카카오 인가 코드, 검색어가 들어 있음)
 * - 인증 실패(401)도 기록하도록 Security 필터보다 먼저 실행한다
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLogFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID = "requestId";
    public static final String USER_ID = "userId";
    private static final String HEADER = "X-Request-Id";

    /** 외부에서 주기적으로 부르는 상태 확인. 실패했을 때만 기록한다 */
    private static final Set<String> HEALTH_CHECKS =
            Set.of("/api/auth/server/alive", "/actuator/health", "/actuator/info");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = UUID.randomUUID().toString().substring(0, 8);
        MDC.put(REQUEST_ID, id);
        response.setHeader(HEADER, id);
        long start = System.nanoTime();
        boolean completed = false;
        try {
            chain.doFilter(request, response);
            completed = true;
        } finally {
            // 예외가 여기까지 올라오면 응답 코드는 아직 200 이지만 결과는 500 이다
            write(request, completed ? response.getStatus() : 500, start);
            MDC.remove(REQUEST_ID);
            MDC.remove(USER_ID);
        }
    }

    private static void write(HttpServletRequest request, int status, long start) {
        Level level = status >= 500 ? Level.WARN
                : HEALTH_CHECKS.contains(request.getRequestURI()) ? Level.DEBUG
                : Level.INFO;
        log.atLevel(level).log("{} {} {} {}ms", request.getMethod(), request.getRequestURI(), status,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
    }
}
