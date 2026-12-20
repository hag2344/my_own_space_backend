package com.nhs.myownspace.global.storage.media;

import com.nhs.myownspace.global.storage.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class ThumbnailUrlResolver {

    private final StorageService storageService;

    /**
     * 여러 이미지의 서명 URL 을 한 번에 발급 (path → URL).
     * 실패해도 글 자체는 보여야 하므로 예외 대신 빈 결과를 돌려준다.
     * (이미지 없는 글은 get(null) 로 조회하므로 null 키를 허용하는 Map 을 쓴다)
     */
    public Map<String, String> resolveAll(Collection<String> paths) {
        List<String> targets = paths.stream().filter(p -> p != null && !p.isBlank()).distinct().toList();
        if (targets.isEmpty()) return new HashMap<>();

        try {
            return storageService.createSignedUrls(targets);
        } catch (Exception e) {
            log.warn("[Thumbnail] signed url skipped. count={}", targets.size(), e);
            return new HashMap<>();
        }
    }

    /** 썸네일로 쓸 첫 번째 이미지 경로 (없으면 null) */
    public static String firstPath(List<String> paths) {
        if (paths == null) return null;
        return paths.stream().filter(p -> p != null && !p.isBlank()).findFirst().orElse(null);
    }
}
