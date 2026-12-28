package com.nhs.myownspace.global.storage.service;

import com.nhs.myownspace.global.exception.BadRequestException;
import com.nhs.myownspace.global.exception.ExternalServiceException;
import com.nhs.myownspace.global.storage.model.UploadFolder;
import com.nhs.myownspace.global.storage.model.UploadedFile;
import com.nhs.myownspace.global.storage.model.UploadedFileRef;
import com.nhs.myownspace.global.storage.repository.UploadedFileRefRepository;
import com.nhs.myownspace.global.storage.repository.UploadedFileRepository;
import com.nhs.myownspace.global.storage.util.ImageType;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.service.MemberGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 업로드한 이미지의 기록(uploaded_file)과 실제 파일 관리.
 * - 저장소 HTTP 호출은 트랜잭션 밖에서 한다 (기다리는 동안 DB 연결을 붙잡지 않도록)
 * - 파일 삭제 순서: 트랜잭션 안에서 "미사용"으로 표시 → 커밋 후 파일 삭제 → 기록 삭제
 *   중간에 실패하면 미사용 기록이 남아 정리 작업(cron)이 다시 지운다
 * - 이미지 1개를 여러 글이 함께 쓸 수 있다 (uploaded_file_ref). 글에서 떨어져 나가도
 *   다른 글이 아직 쓰고 있으면 지우지 않고, 마지막 글에서 떨어질 때만 지운다
 * - used 는 "연결된 글이 하나라도 있는지". ref_type/ref_id 칼럼은 예전 버전 호환용(마지막으로 붙은 글)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadManagerService {

    private final SupabaseStorageService storageService;
    private final UploadedFileRepository uploadedFileRepository;
    private final UploadedFileRefRepository uploadedFileRefRepository;
    private final ApplicationEventPublisher events;
    private final MemberGuard memberGuard;
    private final TransactionTemplate tx;
    private final Object demoUploadLock = new Object();

    public record UploadResult(String path, String url) {}

    /** 글에서 떨어져 나와 지워야 할 파일들 (uploaded_file id) */
    public record UploadsReleasedEvent(List<Long> fileIds) {}

    // 임시 업로드
    public UploadResult uploadTemp(Long userId, MultipartFile file, ImageType type, UploadFolder folder) {
        long size = file.getSize();
        boolean demo = Boolean.TRUE.equals(tx.execute(status -> memberGuard.requireCanUpload(userId, size).isDemo()));
        String path = storageService.uploadPrivate(folder, file, type);

        User userRef = User.builder()
                .id(userId)
                .build();

        UploadedFile meta = UploadedFile.builder()
                .user(userRef)
                .path(path)
                .used(false)
                .build();

        try {
            // 올리는 동안 탈퇴했거나 사진 수가 찼을 수 있어 다시 확인한다
            Runnable save = () -> tx.executeWithoutResult(status -> {
                memberGuard.requireCanUpload(userId, size);
                uploadedFileRepository.save(meta);
            });
            if (demo) {
                // 동시에 올려도 "세고 저장하기"가 겹치지 않게 줄을 세운다. 서버가 한 대라 메모리 잠금으로 충분하다
                synchronized (demoUploadLock) {
                    save.run();
                }
            } else {
                save.run();
            }
        } catch (RuntimeException e) {
            deleteQuietly(path); // 기록 없는 파일은 정리 작업도 찾지 못한다
            throw e;
        }

        String url = storageService.createSignedUrls(List.of(path)).get(path);
        if (url == null) throw ExternalServiceException.failed("이미지 주소 발급에 실패했습니다.", null);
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

        if (files.isEmpty()) return;

        Set<Long> linked = new HashSet<>();
        uploadedFileRefRepository.findByRefTypeAndRefIdAndFile_IdIn(refType, refId, ids(files))
                .forEach(r -> linked.add(r.getFile().getId()));

        LocalDateTime now = LocalDateTime.now();
        List<UploadedFileRef> newRefs = new ArrayList<>();
        files.forEach(f -> {
            if (!linked.contains(f.getId())) {
                newRefs.add(UploadedFileRef.builder().file(f).refType(refType).refId(refId).build());
            }
            if (!f.isUsed()) f.setUsedAt(now);
            f.setUsed(true);
            f.setRefType(refType);
            f.setRefId(refId);
        });

        uploadedFileRefRepository.saveAll(newRefs);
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

        if (files.isEmpty()) return;

        detach(uploadedFileRefRepository.findByRefTypeAndRefIdAndFile_IdIn(refType, refId, ids(files)));
    }

    /** 오래된 미사용 파일 정리 (임시 업로드 + 삭제에 실패해 남은 파일). 정리한 개수를 돌려준다 */
    public int cleanupUnusedBefore(LocalDateTime cutoff) {
        List<UploadedFile> targets = uploadedFileRepository.findByUsedFalseAndCreatedAtBefore(cutoff);
        purge(targets);
        return targets.size();
    }

    /** 커밋 후 호출: 미사용으로 표시된 파일을 실제로 삭제 */
    public void purgeReleased(Collection<Long> fileIds) {
        purge(uploadedFileRepository.findByIdInAndUsedFalse(fileIds));
    }

    private void purge(List<UploadedFile> files) {
        if (files.isEmpty()) return;
        storageService.delete(files.stream().map(UploadedFile::getPath).toList());
        List<Long> fileIds = ids(files);
        tx.executeWithoutResult(status -> {
            uploadedFileRefRepository.deleteAllByFileIds(fileIds);
            uploadedFileRepository.deleteAllByIdInBatch(fileIds);
        });
    }

    /** 미사용으로 표시하고, 실제 삭제는 커밋된 뒤에 한다 (롤백되면 아무것도 지우지 않음) */
    private void release(List<UploadedFile> files) {
        if (files.isEmpty()) return;
        files.forEach(f -> {
            f.setUsed(false);
            f.setRefType(null);
            f.setRefId(null);
            f.setUsedAt(null);
        });
        uploadedFileRepository.saveAll(files);
        events.publishEvent(new UploadsReleasedEvent(files.stream().map(UploadedFile::getId).toList()));
    }

    private void deleteQuietly(String path) {
        try {
            storageService.delete(List.of(path));
        } catch (Exception e) {
            log.warn("[UploadManager] 파일 삭제 실패 path={}", path, e);
        }
    }

    // 글 삭제 시 이미지 전체 삭제
    @Transactional
    public void deleteByRef(Long userId, String refType, Long refId) {

        detach(uploadedFileRefRepository.findByRefTypeAndRefIdAndFile_User_Id(refType, refId, userId));
    }

    /** 탈퇴: 임시 업로드까지 모두 주인을 비우고, 커밋된 뒤에 파일을 지운다 */
    @Transactional
    public void releaseAllOfUser(Long userId) {
        List<Long> fileIds = uploadedFileRepository.findIdsByUserId(userId);
        if (fileIds.isEmpty()) return;

        uploadedFileRefRepository.deleteAllByUserId(userId);
        uploadedFileRepository.disownAllByUserId(userId);
        events.publishEvent(new UploadsReleasedEvent(fileIds));
    }

    /** 글과 이미지의 연결을 끊고, 더 이상 아무 글도 쓰지 않는 이미지만 지울 대상으로 돌린다 */
    private void detach(List<UploadedFileRef> refs) {
        if (refs.isEmpty()) return;

        Map<Long, UploadedFile> files = new LinkedHashMap<>();
        refs.forEach(r -> files.putIfAbsent(r.getFile().getId(), r.getFile()));
        uploadedFileRefRepository.deleteAllInBatch(refs);

        Set<Long> stillUsed = uploadedFileRefRepository.findReferencedFileIds(files.keySet());
        release(files.values().stream().filter(f -> !stillUsed.contains(f.getId())).toList());
    }

    private static List<Long> ids(Collection<UploadedFile> files) {
        return files.stream().map(UploadedFile::getId).toList();
    }

}