package com.nhs.myownspace.global.storage.repository;

import com.nhs.myownspace.global.storage.model.UploadedFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface UploadedFileRepository extends JpaRepository<UploadedFile, Long> {

    // 특정 사용자가 올린 파일들 중, path 목록에 포함되는 것들
    List<UploadedFile> findByUser_IdAndPathIn(
            Long userId,
            Collection<String> paths
    );

    // 아직 사용처(refType/refId) 안 묶인, 오래된 임시 업로드 정리용
    List<UploadedFile> findByUsedFalseAndCreatedAtBefore(LocalDateTime cutoff);

    @Query("select f.id from UploadedFile f where f.user.id = :userId")
    List<Long> findIdsByUserId(@Param("userId") Long userId);

    // 탈퇴: 주인을 비우고 지울 대상으로 표시
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        update UploadedFile f
        set f.user = null, f.used = false, f.refType = null, f.refId = null, f.usedAt = null
        where f.user.id = :userId
    """)
    void disownAllByUserId(@Param("userId") Long userId);

    // 커밋 후 실제로 지울 파일들 (그 사이 다시 사용된 파일은 제외)
    List<UploadedFile> findByIdInAndUsedFalse(Collection<Long> ids);
}