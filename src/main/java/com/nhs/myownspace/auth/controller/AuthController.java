package com.nhs.myownspace.auth.controller;

import com.nhs.myownspace.auth.dto.AuthResult;
import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.auth.dto.WithdrawalRequestDto;
import com.nhs.myownspace.auth.service.AuthService;
import com.nhs.myownspace.auth.service.DemoAccountService;
import com.nhs.myownspace.auth.service.JwtService;
import com.nhs.myownspace.auth.service.RefreshTokenService;
import com.nhs.myownspace.auth.service.WithdrawalService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.global.exception.BadRequestException;
import com.nhs.myownspace.global.security.SecretComparator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final String ACCESS_COOKIE = "token";
    private static final String REFRESH_COOKIE = "refresh_token";
    /** 로그인을 시작할 때 프론트가 만들어 두는 일회용 값 (utils/kakaoLogin.js) */
    private static final String STATE_COOKIE = "oauth_state";
    private static final String STATE_COOKIE_PATH = "/api/auth/kakao";

    /** 탈퇴 화면에서 시작한 state 의 머리말. 일반 로그인용 state 로는 탈퇴할 수 없다 */
    private static final String WITHDRAW_STATE_PREFIX = "withdraw.";

    /** 테스트 계정을 이어 쓰기 위한 값. 로그아웃해도 남는다 */
    private static final String DEMO_COOKIE = "demo_key";
    private static final String DEMO_COOKIE_PATH = "/api/auth/demo";

    private final AuthService authService;
    private final DemoAccountService demoAccountService;
    private final WithdrawalService withdrawalService;

    /**
     * Kakao 로그인 시 Access, Refresh Token 발급 + 최초 로그인 시 자동 회원가입.
     * 로그인을 시작한 브라우저의 요청인지 state 로 확인한다 (로그인 CSRF 방지:
     * 공격자의 인가 코드로 피해자를 공격자 계정에 로그인시키는 것을 막는다)
     */
    @GetMapping("/kakao")
    public ResponseEntity<?> kakaoLogin(@RequestParam String code,
                                        @RequestParam(required = false) String state,
                                        @CookieValue(value = STATE_COOKIE, required = false) String expectedState){
        if (!SecretComparator.matches(expectedState, state)) {
            throw new BadRequestException("로그인 요청을 확인할 수 없습니다. 다시 로그인해 주세요.");
        }

        AuthResult result = authService.loginWithKakao(code);

        if (!result.isSuccess()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(result.getMessage()));
        }

        return withTokenCookies(result.getAccessToken(), result.getRefreshToken())
                .header(HttpHeaders.SET_COOKIE, cookie(STATE_COOKIE, "", STATE_COOKIE_PATH, Duration.ZERO).toString())
                .body(ApiResponse.ok(null, "login success"));
    }

    /** 테스트 계정으로 로그인. 쓰던 계정이 있으면 이어서, 없으면 새로 만든다 */
    @PostMapping("/demo")
    public ResponseEntity<?> demoLogin(@CookieValue(value = DEMO_COOKIE, required = false) String key) {
        DemoAccountService.DemoLogin login = demoAccountService.login(key);

        return withTokenCookies(login.tokens().accessToken(), login.tokens().refreshToken())
                .header(HttpHeaders.SET_COOKIE,
                        cookie(DEMO_COOKIE, login.key(), DEMO_COOKIE_PATH, login.remaining()).toString())
                .body(ApiResponse.ok(null, "login success"));
    }

    /**
     * 로그인 인증 확인 (JWT 검증)
     */
    @GetMapping("/check")
    public ResponseEntity<?> checkLogin(@CookieValue(value = ACCESS_COOKIE, required = false) String token){

        if(!authService.isValidToken(token)){
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("invalid or expired access token"));
        }

        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    /**
     * Access Token 만료 시 Refresh Token으로 재발급.
     * refresh 토큰도 매번 새로 바꾼다(rotation). 실패하면 401.
     */
    @GetMapping("/refresh")
    public ResponseEntity<?> refreshToken(@CookieValue(value = REFRESH_COOKIE, required = false) String refreshToken){

        RefreshTokenService.TokenPair tokens = authService.refreshToken(refreshToken);

        return withTokenCookies(tokens.accessToken(), tokens.refreshToken())
                .body(ApiResponse.ok(null, "refreshed"));
    }

    /**
     * 로그아웃 (refresh 토큰 폐기 + 쿠키 즉시 만료)
     */
    @PostMapping("/logout")
    public ResponseEntity<?> logout(@CookieValue(value = REFRESH_COOKIE, required = false) String refreshToken) {

        authService.logout(refreshToken);

        return withoutTokenCookies()
                .body(ApiResponse.ok(null, "logout success"));
    }

    /**
     * 회원 탈퇴. 카카오에 다시 로그인해 받은 code 로 본인인지 확인한 뒤 모든 데이터를 지운다.
     * (oauth_state 쿠키가 전송되는 경로여야 하므로 /kakao 아래에 둔다)
     */
    @PostMapping("/kakao/withdraw")
    public ResponseEntity<?> withdraw(@AuthenticationPrincipal LoginUser user,
                                      @Valid @RequestBody WithdrawalRequestDto request,
                                      @CookieValue(value = STATE_COOKIE, required = false) String expectedState) {
        if (!SecretComparator.matches(expectedState, request.state())
                || !request.state().startsWith(WITHDRAW_STATE_PREFIX)) {
            throw new BadRequestException("탈퇴 요청을 확인할 수 없습니다. 탈퇴 화면에서 다시 시작해 주세요.");
        }

        withdrawalService.withdraw(user.userId(), request.code());

        return withoutTokenCookies()
                .header(HttpHeaders.SET_COOKIE, cookie(STATE_COOKIE, "", STATE_COOKIE_PATH, Duration.ZERO).toString())
                .body(ApiResponse.ok(null, "withdrawn"));
    }

    private static ResponseEntity.BodyBuilder withoutTokenCookies() {
        return ResponseEntity.ok()
                .headers(h -> {
                    h.add(HttpHeaders.SET_COOKIE, cookie(ACCESS_COOKIE, "", Duration.ZERO).toString());
                    h.add(HttpHeaders.SET_COOKIE, cookie(REFRESH_COOKIE, "", Duration.ZERO).toString());
                });
    }

    private static ResponseEntity.BodyBuilder withTokenCookies(String accessToken, String refreshToken) {
        return ResponseEntity.ok()
                .headers(h -> {
                    h.add(HttpHeaders.SET_COOKIE, cookie(ACCESS_COOKIE, accessToken, JwtService.ACCESS_TTL).toString());
                    h.add(HttpHeaders.SET_COOKIE, cookie(REFRESH_COOKIE, refreshToken, JwtService.REFRESH_TTL).toString());
                });
    }

    private static ResponseCookie cookie(String name, String value, Duration maxAge) {
        return cookie(name, value, "/", maxAge);
    }

    private static ResponseCookie cookie(String name, String value, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(true)
                .path(path)
                // 프론트와 API 는 같은 출처(Vercel rewrite)라 다른 사이트 요청에 쿠키를 보낼 필요가 없다
                .sameSite("Lax")
                .maxAge(maxAge)
                .build();
    }

    /**
     *  현재 서버 ON/OFF 조회
     */
    @GetMapping("/server/state")
    public String serverState() {
        return "ON";
    }

    /**
     *  현재 서버 수면 상태인지 조회 (cron으로 주기적으로 보냄)
     *  render 무료 클라우드 서버는 15분동안 요청 없으면 수면상태
     *  현재 cron으로 12분마다 요청 보내어 수면상태 방지 중
     *  cron 사이트 (cron-job.org)
     *  DB 상태와 배포된 버전은 /api/health
     */
    @GetMapping("/server/alive")
    public ResponseEntity<?> keepAlive() {
        return ResponseEntity.ok(Map.of(
                "success", true,
                "status", "alive"
        ));
    }

}

