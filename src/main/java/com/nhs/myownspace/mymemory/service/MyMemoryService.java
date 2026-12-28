package com.nhs.myownspace.mymemory.service;

import com.nhs.myownspace.global.exception.NotFoundException;
import com.nhs.myownspace.global.security.HtmlSanitizer;
import com.nhs.myownspace.global.storage.html.SupabaseImageHtmlRewriter;
import com.nhs.myownspace.global.storage.media.ThumbnailUrlResolver;
import com.nhs.myownspace.global.storage.service.UploadManagerService;
import com.nhs.myownspace.global.util.PageRequests;
import com.nhs.myownspace.mymemory.dto.MyMemoryMapper;
import com.nhs.myownspace.mymemory.dto.MyMemoryRequestDto;
import com.nhs.myownspace.mymemory.dto.MyMemoryResponseDto;
import com.nhs.myownspace.mymemory.entity.MyMemory;
import com.nhs.myownspace.mymemory.repository.MyMemoryRepository;
import com.nhs.myownspace.user.service.MemberGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 내 추억 서비스.
 * DB 작업만 트랜잭션(tx)으로 묶고, 이미지 서명(저장소 HTTP 호출)은 트랜잭션이 끝난 뒤에 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MyMemoryService {

    private static final String REF_TYPE = "MYMEMORY";
    private static final Sort LIST_SORT = Sort.by(
            Sort.Order.desc("createdAt"),
            Sort.Order.desc("updatedAt")
    );

    private final MyMemoryRepository myMemoryRepository;
    private final UploadManagerService uploadManagerService; // 이미지 메타/정리
    private final SupabaseImageHtmlRewriter supabaseImageHtmlRewriter;
    private final ThumbnailUrlResolver thumbnailUrlResolver;
    private final HtmlSanitizer htmlSanitizer;
    private final MemberGuard memberGuard;
    private final TransactionTemplate tx;

    /** 내 추억 목록 (제목/내용 검색) */
    public Page<MyMemoryResponseDto> getMyMemories(Long userId, int page, int size, String q) {
        Pageable pageable = PageRequests.of(page, size, LIST_SORT);
        String keyword = (q == null) ? "" : q.trim();

        Page<MyMemory> result = keyword.isEmpty()
                ? myMemoryRepository.findByUser_Id(userId, pageable)
                : myMemoryRepository.searchByUser_IdAndKeyword(userId, keyword, pageable);

        // 글마다 첫 이미지를 썸네일로. 서명 URL 은 한 번에 묶어서 발급
        Map<Long, List<String>> pathsById = new HashMap<>();
        result.forEach(m -> pathsById.put(m.getId(), MyMemoryMapper.fromJson(m.getImagePathsJson())));
        Map<String, String> urls = thumbnailUrlResolver.resolveAll(
                pathsById.values().stream().map(ThumbnailUrlResolver::firstPath).toList());

        return result.map(m -> {
            List<String> paths = pathsById.get(m.getId());
            return MyMemoryMapper.responseDto(m, paths, urls.get(ThumbnailUrlResolver.firstPath(paths)));
        });
    }

    /**
     * 내 추억 단건 조회
     * - DB contentHtml 안에 있는 img src를 모두 fresh signed URL로 교체해서 내려준다.
     */
    public MyMemoryResponseDto getMyMemory(Long userId, Long id) {
        return toDetailResponse(findMine(userId, id));
    }

    /** 내 추억 생성 */
    public MyMemoryResponseDto create(Long userId, MyMemoryRequestDto req) {
        MyMemory saved = tx.execute(status -> {
            memberGuard.requireCanCreate(userId, MyMemory.class, req.getContentHtml());
            cleanRequest(userId, req, List.of());
            MyMemory created = myMemoryRepository.save(MyMemoryMapper.createEntity(req, userId));

            // 이 글에서 사용하는 이미지들 used=true + refType/refId 매핑
            uploadManagerService.markUsed(userId, REF_TYPE, created.getId(), req.getImagePaths());
            return created;
        });
        log.info("내 추억 생성 완료 id={}", saved.getId());
        return toDetailResponse(saved);
    }

    /** 내 추억 수정 */
    public MyMemoryResponseDto update(Long userId, Long id, MyMemoryRequestDto req) {
        MyMemory updated = tx.execute(status -> {
            memberGuard.requireCanUpdate(userId, req.getContentHtml());
            MyMemory myMemory = findMine(userId, id);
            List<String> oldPaths = MyMemoryMapper.fromJson(myMemory.getImagePathsJson());
            cleanRequest(userId, req, oldPaths);

            MyMemoryMapper.updateEntity(myMemory, req);

            // 새로 사용되는 이미지 마킹 + 더 이상 쓰이지 않는 이미지 삭제
            uploadManagerService.markUsed(userId, REF_TYPE, id, req.getImagePaths());
            uploadManagerService.deleteRemovedOnUpdate(userId, REF_TYPE, id, oldPaths, req.getImagePaths());
            return myMemory;
        });
        log.info("내 추억 수정 완료 id={}", id);
        return toDetailResponse(updated);
    }

    /** 내 추억 삭제 (매핑된 이미지 포함) */
    @Transactional
    public void delete(Long userId, Long id) {
        memberGuard.requireMember(userId);
        MyMemory myMemory = findMine(userId, id);

        uploadManagerService.deleteByRef(userId, REF_TYPE, myMemory.getId());
        myMemoryRepository.delete(myMemory);
        log.info("내 추억 삭제 성공 id={}", id);
    }

    /**
     * 저장 전 요청 정리
     * - 이미지 경로: 내가 업로드한 것만 허용 (아니면 400)
     * - 본문 HTML: 스크립트성 요소 제거 + 등록되지 않은 저장소 이미지 제거
     */
    private void cleanRequest(Long userId, MyMemoryRequestDto req, List<String> alreadyAttached) {
        List<String> paths = uploadManagerService.requireOwnedPaths(userId, req.getImagePaths(), alreadyAttached);
        String html = htmlSanitizer.sanitize(req.getContentHtml());
        req.setImagePaths(paths);
        req.setContentHtml(supabaseImageHtmlRewriter.removeUnlistedStorageImages(html, paths));
    }

    private MyMemory findMine(Long userId, Long id) {
        return myMemoryRepository.findByIdAndUser_Id(id, userId)
                .orElseThrow(() -> new NotFoundException("추억을 찾을 수 없습니다."));
    }

    private MyMemoryResponseDto toDetailResponse(MyMemory m) {
        List<String> paths = MyMemoryMapper.fromJson(m.getImagePathsJson());
        Map<String, String> urls = thumbnailUrlResolver.resolveAll(paths);
        // 예전에 정화 없이 저장된 글도 있으므로 조회할 때도 한 번 더 정화
        String safeHtml = htmlSanitizer.sanitize(m.getContentHtml());
        String signedHtml = supabaseImageHtmlRewriter.rewriteImgSrcWithSignedUrl(safeHtml, paths, urls);
        return MyMemoryMapper.responseDto(m, paths, urls.get(ThumbnailUrlResolver.firstPath(paths)), signedHtml);
    }
}
