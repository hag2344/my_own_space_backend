package com.nhs.myownspace.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import com.nhs.myownspace.global.util.UrlUtil;
import com.nhs.myownspace.auth.dto.KakaoUserInfoDto;

@Slf4j
@Service
public class KakaoService {

    /** 토큰 API: "error_code":"KOE320", 사용자 API: "code":-401 */
    private static final Pattern KAKAO_ERROR_CODE =
            Pattern.compile("\"(?:error_code|code)\"\\s*:\\s*\"?([A-Z0-9-]{1,10})\\b");

    private final RestTemplate restTemplate;
    private final String KAKAO_REST_KEY;
    private final String CORS_ALLOWED_ORIGIN;

    public KakaoService(RestTemplateBuilder restTemplateBuilder,
                        @Value("${kakao.rest.key}") String kakao_rest_key,
                        @Value("${cors.allowed-origin}") String cors_allowed_origin ){
        // 카카오가 응답하지 않아도 요청 스레드와 DB 연결을 오래 붙잡지 않도록 시간 제한
        this.restTemplate = restTemplateBuilder
                .connectTimeout(Duration.ofSeconds(5))
                .readTimeout(Duration.ofSeconds(5))
                .build();
        this.KAKAO_REST_KEY = kakao_rest_key;
        this.CORS_ALLOWED_ORIGIN = cors_allowed_origin;
    }

    /**
     * 인가 코드로 카카오 사용자 정보 조회
     */
    public KakaoUserInfoDto getUserInfoFromCode(String code){
        try {
            String accessToken = getAccessToken(code);
            if(accessToken == null || accessToken.isEmpty()){
                return null;
            }

            return getUserProfile(accessToken);

        } catch (Exception e){
            log.error("카카오 사용자 정보 조회 중 오류 발생", e);
            return null;
        }
    }

    /**
     * 인가 코드로 Access Token 발급
     */
    @SuppressWarnings("unchecked")
    private String getAccessToken(String code){
        try {
            String tokenUrl = "https://kauth.kakao.com/oauth/token";

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            // 값은 전송할 때 인코딩된다 (code 에 &, = 가 있어도 다른 파라미터가 되지 않음)
            MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
            body.add("grant_type", "authorization_code");
            body.add("client_id", KAKAO_REST_KEY);
            body.add("redirect_uri", CORS_ALLOWED_ORIGIN + "/oauth/kakao");
            body.add("code", code);

            HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(body, headers);

            Map<String, Object> response = restTemplate.postForObject(tokenUrl,entity,Map.class);

            if(response == null || !response.containsKey("access_token")){
                log.warn("카카오 Access Token 응답에 access_token 이 없습니다");
                return null;
            }

            String token = (String) response.get("access_token");
            log.debug("카카오 Access Token 발급 성공");
            return token;

        } catch (RestClientResponseException e) {
            logErrorResponse("토큰 발급", e);
        } catch (RestClientException e) {
            log.error("카카오 토큰 발급 중 통신 오류", e);
        }
        return null;
    }

    /**
     * Access Token 으로 사용자 프로필 조회
     */
    @SuppressWarnings("unchecked")
    private KakaoUserInfoDto getUserProfile(String accessToken){
        try{
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            ResponseEntity<Map> response = restTemplate.exchange(
                    "https://kapi.kakao.com/v2/user/me",
                    HttpMethod.GET,
                    entity,
                    Map.class
            );

            if (response.getStatusCode() != HttpStatus.OK) {
                log.warn("카카오 사용자 조회 응답 상태 비정상: {}", response.getStatusCode());
                return null;
            }

            Map<String, Object> body = (Map<String, Object>) response.getBody();
            if (body == null){
                log.warn("카카오 API 응답이 비어 있음");
                return null;
            }

            String providerId = String.valueOf(body.get("id"));

            Map<String, Object> kakaoAccount = (Map<String, Object>) body.get("kakao_account");
            Map<String, Object> profile = kakaoAccount != null
                    ? (Map<String, Object>) kakaoAccount.get("profile")
                    : null;

            String nickname = profile != null ? (String) profile.get("nickname") : "사용자";
            String profileImage = null;

            if (profile != null){
                // 최신 카카오 프로필 키
                profileImage = UrlUtil.forceHttps((String) profile.get("profile_image_url"));
                // 구버전 카카오 프로필 키
                if (profileImage == null){
                    profileImage = UrlUtil.forceHttps((String) profile.get("profile_image"));
                }
                if (profileImage == null){
                    profileImage = UrlUtil.forceHttps((String) profile.get("thumbnail_image_url"));
                }
            }

            return new KakaoUserInfoDto(providerId, nickname, profileImage);

        } catch (RestClientResponseException e) {
            logErrorResponse("사용자 정보 조회", e);
        } catch (RestClientException e) {
            log.error("카카오 사용자 정보 조회 중 통신 오류", e);
        }
        return null;
    }

    /**
     * 카카오가 오류로 응답했을 때의 로그.
     * 응답 본문(예외 메시지에도 들어 있음)에는 인가 코드가 포함될 수 있어 상태와 오류 코드만 남긴다.
     */
    private static void logErrorResponse(String action, RestClientResponseException e) {
        Matcher m = KAKAO_ERROR_CODE.matcher(e.getResponseBodyAsString());
        log.error("카카오 {} 실패 - status: {}, code: {}",
                action, e.getStatusCode().value(), m.find() ? m.group(1) : "-");
    }
}
