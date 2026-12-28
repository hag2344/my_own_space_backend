package com.nhs.myownspace.global.storage.repository;

import com.nhs.myownspace.global.storage.model.UploadedFileRef;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public interface UploadedFileRefRepository extends JpaRepository<UploadedFileRef, Long> {

    // 이 사용자의 특정 글에 연결된 이미지들 (글 삭제 시)
    List<UploadedFileRef> findByRefTypeAndRefIdAndFile_User_Id(String refType, Long refId, Long userId);

    // 특정 글과 주어진 파일들 사이의 연결 (저장/수정 시)
    List<UploadedFileRef> findByRefTypeAndRefIdAndFile_IdIn(String refType, Long refId, Collection<Long> fileIds);

    // 탈퇴: 이 사용자의 이미지 연결 전부
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UploadedFileRef r where r.file.id in (select f.id from UploadedFile f where f.user.id = :userId)")
    void deleteAllByUserId(@Param("userId") Long userId);

    // 파일 기록을 지울 때 남은 연결도 함께
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UploadedFileRef r where r.file.id in :fileIds")
    void deleteAllByFileIds(@Param("fileIds") Collection<Long> fileIds);

    // 주어진 파일 중 아직 어떤 글이든 쓰고 있는 파일
    @Query("select distinct r.file.id from UploadedFileRef r where r.file.id in :fileIds")
    Set<Long> findReferencedFileIds(@Param("fileIds") Collection<Long> fileIds);
}
