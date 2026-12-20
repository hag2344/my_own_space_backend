package com.nhs.myownspace.global.storage.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.nhs.myownspace.global.exception.ExternalServiceException;
import com.nhs.myownspace.global.storage.model.UploadFolder;
import com.nhs.myownspace.global.storage.util.ImageType;
import io.netty.channel.ChannelOption;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.multipart.MultipartFile;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class SupabaseStorageService implements StorageService {

    @Value("${supabase.url}")
    private String supabaseUrl;

    @Value("${supabase.service-role-key}")
    private String serviceRoleKey;

    @Value("${supabase.bucket}")
    private String bucket;

    @Value("${supabase.sign-expires:3600}")
    private int expiresIn;

    /** 요청 한 번에 보낼 최대 경로 수 */
    private static final int MAX_BATCH = 500;

    /**
     * 발급한 서명 URL 재사용. 유효 시간의 절반까지만 써서, 받은 주소는 항상 절반 이상 유효하다.
     * 주소가 그대로면 브라우저도 이미지를 다시 내려받지 않는다.
     * (경로 소유 확인은 이 서비스를 부르기 전에 끝난다)
     */
    private Cache<String, String> signedUrlCache;

    // 나중에 HttpClient를 붙여서 생성할 거라 final 제거
    private WebClient webClient;

    @PostConstruct
    public void init() {
        // 설정값 로그로 한 번 확인
        log.info("[Supabase] url={}, bucket={}, expiresIn={}", supabaseUrl, bucket, expiresIn);

        this.signedUrlCache = Caffeine.newBuilder()
                .maximumSize(5_000)
                .expireAfterWrite(Duration.ofSeconds(expiresIn / 2))
                .build();

        // DNS queryTimeout 등을 명시적으로 지정한 HttpClient
        HttpClient httpClient = HttpClient.create()
                .responseTimeout(Duration.ofSeconds(30))              // 응답 타임아웃 30초
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 5000);  // 연결 타임아웃 5초

        this.webClient = WebClient.builder()
                .baseUrl(supabaseUrl) // ex) https://xuclrzujtnkekvdsldeh.supabase.co
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }

    @Override
    public String uploadPrivate(UploadFolder folder, MultipartFile file, ImageType type) {
        // 확장자는 사용자가 보낸 파일 이름이 아니라 검사로 판별한 실제 형식 기준
        String path = folder.name().toLowerCase() + "/" + UUID.randomUUID() + type.extension();

        String objectPath = String.format("/storage/v1/object/%s/%s", bucket, path);
        log.info("[Storage] upload start bucket={}, path={}, size={}", bucket, path, file.getSize());
        try{
            webClient.post()
                    .uri(objectPath)
                    .header("Authorization", "Bearer " + serviceRoleKey)
                    .header("apikey", serviceRoleKey)
                    .contentType(MediaType.parseMediaType(type.contentType()))
                    .contentLength(file.getSize())
                    // 파일 전체를 메모리에 올리지 않고 스트림으로 전송
                    .bodyValue(file.getResource())
                    .retrieve()
                    .toBodilessEntity()
                    .block(Duration.ofSeconds(30)); // 전체 HTTP 요청 타임아웃도 명시

            log.info("[Storage] upload success path={}", path);
            return path; // DB 에는 이 path만 저장 (예: "mymemory/uuid.png")
        }
        catch (Exception e){
            // Timeout 계열이면 504, 그 외 저장소 오류는 502
            if (e instanceof java.util.concurrent.TimeoutException
                    || e.getCause() instanceof java.util.concurrent.TimeoutException) {
                throw ExternalServiceException.timeout("업로드 서버 응답이 지연되었습니다. 잠시 후 다시 시도해 주세요.", e);
            }
            throw ExternalServiceException.failed("이미지 저장소 업로드에 실패했습니다.", e);
        }
    }

    @Override
    public Map<String, String> createSignedUrls(Collection<String> paths) {
        Map<String, String> urls = new LinkedHashMap<>();
        List<String> toSign = new ArrayList<>();
        for (String path : new LinkedHashSet<>(paths)) {
            String cached = signedUrlCache.getIfPresent(path);
            if (cached != null) urls.put(path, cached);
            else toSign.add(path);
        }

        for (int i = 0; i < toSign.size(); i += MAX_BATCH) {
            Map<String, String> signed = requestSignedUrls(toSign.subList(i, Math.min(i + MAX_BATCH, toSign.size())));
            signedUrlCache.putAll(signed);
            urls.putAll(signed);
        }
        return urls;
    }

    /** POST /object/sign/{bucket} : 경로마다 결과(signedURL 또는 error)를 배열로 돌려준다 */
    private Map<String, String> requestSignedUrls(List<String> paths) {
        try {
            List<SignResult> results = webClient.post()
                    .uri("/storage/v1/object/sign/{bucket}", bucket)
                    .header("Authorization", "Bearer " + serviceRoleKey)
                    .header("apikey", serviceRoleKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(Map.of("expiresIn", expiresIn, "paths", paths))
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<List<SignResult>>() {})
                    .block(Duration.ofSeconds(30));

            Map<String, String> urls = new LinkedHashMap<>();
            for (SignResult r : results == null ? List.<SignResult>of() : results) {
                if (r.signedURL() == null) {
                    log.warn("[Storage] sign skipped path={}, error={}", r.path(), r.error());
                } else {
                    urls.put(r.path(), toAbsoluteUrl(r.signedURL()));
                }
            }
            return urls;
        } catch (Exception e) {
            throw ExternalServiceException.failed("이미지 주소 발급에 실패했습니다.", e);
        }
    }

    /** 응답은 "/object/sign/..." 형태 → 프론트에서 바로 쓸 수 있는 절대 URL 로 */
    private String toAbsoluteUrl(String signedUrl) {
        if (signedUrl.startsWith("http://") || signedUrl.startsWith("https://")) return signedUrl;

        String path = signedUrl.startsWith("/") ? signedUrl.substring(1) : signedUrl;
        if (!path.startsWith("storage/v1/")) path = "storage/v1/" + path;
        return supabaseUrl + "/" + path;
    }

    /** DELETE /object/{bucket} : 여러 파일을 한 번에 삭제. 없는 파일은 저장소가 무시한다 */
    @Override
    public void delete(Collection<String> paths) {
        List<String> targets = List.copyOf(paths);
        for (int i = 0; i < targets.size(); i += MAX_BATCH) {
            List<String> batch = targets.subList(i, Math.min(i + MAX_BATCH, targets.size()));
            try {
                webClient.method(HttpMethod.DELETE)
                        .uri("/storage/v1/object/{bucket}", bucket)
                        .header("Authorization", "Bearer " + serviceRoleKey)
                        .header("apikey", serviceRoleKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(Map.of("prefixes", batch))
                        .retrieve()
                        .toBodilessEntity()
                        .block(Duration.ofSeconds(30));
            } catch (Exception e) {
                throw ExternalServiceException.failed("이미지 삭제에 실패했습니다.", e);
            }
            signedUrlCache.invalidateAll(batch);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SignResult(String path, String error, String signedURL) {}
}
