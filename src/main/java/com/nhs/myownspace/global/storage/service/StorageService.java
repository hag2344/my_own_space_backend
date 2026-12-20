package com.nhs.myownspace.global.storage.service;

import com.nhs.myownspace.global.storage.model.UploadFolder;
import com.nhs.myownspace.global.storage.util.ImageType;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;
import java.util.Map;

public interface StorageService {
    String uploadPrivate(UploadFolder folder, MultipartFile file, ImageType type);

    /** 서명 URL 일괄 발급 (path → URL). 존재하지 않는 파일은 결과에서 빠진다 */
    Map<String, String> createSignedUrls(Collection<String> paths);

    /** 여러 파일 삭제. 이미 없는 파일은 무시한다 */
    void delete(Collection<String> paths);
}