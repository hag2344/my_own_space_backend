package com.nhs.myownspace.global.storage.html;

import com.nhs.myownspace.global.storage.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Set;

/**
 * HTML 본문 안의 우리 저장소(Supabase) 이미지 처리.
 * - 저장소 이미지는 "이 글에 등록되고 소유가 확인된 경로(allowedPaths)"만 남기고 나머지는 제거한다.
 *   (남의 경로를 본문에 숨겨 넣어 서명 URL을 받아 가는 저장소 IDOR 방지)
 * - 조회 시 남은 이미지는 새 signed URL 로 바꿔 준다.
 * - 우리 저장소가 아닌 외부 이미지는 건드리지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SupabaseImageHtmlRewriter {

    private final StorageService storageService;

    /** 저장 시: allowedPaths 에 없는 저장소 이미지를 제거 */
    public String removeUnlistedStorageImages(String html, Collection<String> allowedPaths) {
        return process(html, allowedPaths, false);
    }

    /** 조회 시: allowedPaths 의 저장소 이미지는 새 signed URL 로 교체, 나머지 저장소 이미지는 제거 */
    public String rewriteImgSrcWithSignedUrl(String html, Collection<String> allowedPaths) {
        return process(html, allowedPaths, true);
    }

    private String process(String html, Collection<String> allowedPaths, boolean sign) {
        if (html == null || html.isBlank()) return html;
        Set<String> allowed = allowedPaths == null ? Set.of() : Set.copyOf(allowedPaths);

        Document doc = Jsoup.parseBodyFragment(html);
        doc.outputSettings().prettyPrint(false);

        for (Element img : doc.select("img[src]")) {
            String objectPath = extractSupabaseObjectPath(img.attr("src"));
            if (objectPath == null || objectPath.isBlank()) continue; // 외부 이미지

            if (!allowed.contains(objectPath)) {
                log.warn("[SupabaseImageHtmlRewriter] 등록되지 않은 저장소 이미지 제거 path={}", objectPath);
                img.remove();
                continue;
            }
            if (sign) {
                try {
                    img.attr("src", storageService.createSignedUrl(objectPath));
                } catch (Exception e) {
                    log.warn("[SupabaseImageHtmlRewriter] signed url 생성 실패 path={}", objectPath, e);
                }
            }
        }
        return doc.body().html();
    }

    /**
     * Supabase signed URL에서 object path(mymemory/uuid.png)를 추출
     *
     * 예)
     *   https://xxx.supabase.co/storage/v1/object/sign/<bucket>/mymemory/xxx.png?token=...
     *   → "mymemory/xxx.png"
     */
    private String extractSupabaseObjectPath(String src) {
        if (src == null || src.isBlank()) return null;
        try {
            URI uri = new URI(src);

            // data:, blob: 같은 스킴은 path가 null 이거나 우리가 원하는 형식이 아님
            String path = uri.getPath(); // /storage/v1/object/sign/<bucket>/mymemory/xxx.png
            if (path == null || path.isBlank()) {
                return null;
            }

            // "/storage/v1/object/sign/" 뒤부터 "<bucket>/objectPath"
            String prefix = "/storage/v1/object/sign/";
            int idx = path.indexOf(prefix);
            if (idx < 0) {
                // 혹시 "/object/sign/" 형식이면 그것도 허용
                prefix = "/object/sign/";
                idx = path.indexOf(prefix);
                if (idx < 0) return null;
            }

            String after = path.substring(idx + prefix.length()); // "<bucket>/objectPath"
            int slashIdx = after.indexOf('/');
            if (slashIdx < 0) return null;

            // "mymemory/xxx.png" (URL 인코딩 되어 있을 수 있음)
            String encoded = after.substring(slashIdx + 1);
            if (encoded.isBlank()) return null;

            return URLDecoder.decode(encoded, StandardCharsets.UTF_8);

        } catch (Exception e) {
            log.warn("[SupabaseImageHtmlRewriter] Supabase URL 파싱 실패 src={}", src, e);
            return null;
        }
    }
}