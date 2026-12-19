package com.nhs.myownspace.global.storage.service;

import com.nhs.myownspace.global.exception.BadRequestException;
import com.nhs.myownspace.global.storage.model.UploadFolder;
import com.nhs.myownspace.global.storage.model.UploadedFile;
import com.nhs.myownspace.global.storage.repository.UploadedFileRepository;
import com.nhs.myownspace.global.storage.util.ImageType;
import com.nhs.myownspace.user.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UploadManagerService {

    private final SupabaseStorageService storageService;
    private final UploadedFileRepository uploadedFileRepository;

    public record UploadResult(String path, String url) {}

    // 임시 업로드
    @Transactional
    public UploadResult uploadTemp(Long userId, MultipartFile file, ImageType type, UploadFolder folder) {
        String path = storageService.uploadPrivate(folder, file, type);
        String url = storageService.createSignedUrl(path);

        User userRef = User.builder()
                .id(userId)
                .build();

        UploadedFile meta = UploadedFile.builder()
                .user(userRef)
                .path(path)
                .used(false)
                .build();

        uploadedFileRepository.save(meta);
        return new UploadResult(path, url);
    }

    /**
     * 글에 붙이려는 이미지 경로가 모두 "이 사용자가 업로드한 것"인지 확인 (저장소 IDOR 방지).
     * - alreadyAttached: 수정 시 이 글에 이미 붙어 있던 경로 (그대로 두는 것은 허용)
     * - 빈 값/중복은 걸러서 정리된 목록을 돌려준다
     * - 하나라도 남의 경로이거나 업로드 기록이 없으면 400
     */
    public List<String> requireOwnedPaths(Long userId, Collection<String> paths, Collection<String> alreadyAttached) {
        if (paths == null || paths.isEmpty()) return List.of();

        List<String> requested = paths.stream()
                .filter(p -> p != null && !p.isBlank())
                .distinct()
                .toList();

        Set<String> allowed = new HashSet<>(alreadyAttached == null ? List.of() : alreadyAttached);
        List<String> toCheck = requested.stream().filter(p -> !allowed.contains(p)).toList();
        if (!toCheck.isEmpty()) {
            uploadedFileRepository.findByUser_IdAndPathIn(userId, toCheck)
                    .forEach(f -> allowed.add(f.getPath()));
        }

        if (!allowed.containsAll(requested)) {
            throw new BadRequestException("사용할 수 없는 이미지가 포함되어 있습니다.");
        }
        return requested;
    }

    // 글 저장 시 사용 확정 (String path 일 경우 오버로딩)
    public void markUsed(Long userId, String refType, Long refId, String path) {
        if (path == null || path.isBlank()) return;

        markUsed(userId, refType, refId, List.of(path));
    }

    // 글 저장 시 사용 확정
    @Transactional
    public void markUsed(Long userId, String refType, Long refId, Collection<String> paths) {
        if (paths == null || paths.isEmpty()) return;


        List<UploadedFile> files =
                uploadedFileRepository.findByUser_IdAndPathIn(
                        userId,
                        paths
                );

        LocalDateTime now = LocalDateTime.now();
        files.forEach(f -> {
            f.setUsed(true);
            f.setRefType(refType);
            f.setRefId(refId);
            f.setUsedAt(now);
        });

        uploadedFileRepository.saveAll(files);
    }

    // 수정 시 빠진 이미지 삭제
    @Transactional
    public void deleteRemovedOnUpdate(
            Long userId,
            String refType,
            Long refId,
            Collection<String> oldPaths,
            Collection<String> newPaths
    ) {
        if (oldPaths == null || oldPaths.isEmpty()) return;

        Set<String> removed = new HashSet<>(oldPaths);
        if (newPaths != null) removed.removeAll(newPaths);
        if (removed.isEmpty()) return;


        List<UploadedFile> files =
                uploadedFileRepository.findByUser_IdAndPathIn(
                        userId,
                        removed
                );

        files.stream()
                .filter(f -> refType.equals(f.getRefType())
                        && Objects.equals(refId, f.getRefId()))
                .forEach(this::deletePhysicalAndMeta);
    }

    // 아직 미사용 + 오래된 파일 정리용
    public List<UploadedFile> findUnusedBefore(LocalDateTime cutoff) {
        return uploadedFileRepository.findByUsedFalseAndCreatedAtBefore(cutoff);
    }

    // 공통 삭제 처리
    public void deletePhysicalAndMeta(UploadedFile file) {
        try {
            storageService.delete(file.getPath());
        } catch (Exception e) {
            log.warn("[UploadManager] Supabase delete 실패 path={}", file.getPath(), e);
        }
        uploadedFileRepository.delete(file);
    }

    // 글 삭제 시 이미지 전체 삭제
    @Transactional
    public void deleteByRef(Long userId, String refType, Long refId) {

        List<UploadedFile> files =
                uploadedFileRepository.findByRefTypeAndRefIdAndUser_Id(
                        refType,
                        refId,
                        userId
                );

        files.forEach(this::deletePhysicalAndMeta);
    }

}