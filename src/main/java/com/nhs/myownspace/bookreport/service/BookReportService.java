package com.nhs.myownspace.bookreport.service;

import com.nhs.myownspace.bookreport.dto.BookReportMapper;
import com.nhs.myownspace.bookreport.dto.BookReportRequestDto;
import com.nhs.myownspace.bookreport.dto.BookReportResponseDto;
import com.nhs.myownspace.bookreport.entity.BookReport;
import com.nhs.myownspace.bookreport.repository.BookReportRepository;
import com.nhs.myownspace.global.exception.NotFoundException;
import com.nhs.myownspace.global.storage.media.ThumbnailUrlResolver;
import com.nhs.myownspace.global.storage.service.UploadManagerService;
import com.nhs.myownspace.global.util.PageRequests;
import com.nhs.myownspace.user.service.MemberGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

/**
 * 독서 기록 서비스.
 * DB 작업만 트랜잭션(tx)으로 묶고, 표지 서명(저장소 HTTP 호출)은 트랜잭션이 끝난 뒤에 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookReportService {

    private static final String REF_TYPE = "BOOKREPORT";
    private static final Sort LIST_SORT = Sort.by(
            Sort.Order.desc("createdAt"),
            Sort.Order.desc("updatedAt")
    );

    private final BookReportRepository bookReportRepository;
    private final UploadManagerService uploadManagerService;
    private final ThumbnailUrlResolver thumbnailUrlResolver;
    private final MemberGuard memberGuard;
    private final TransactionTemplate tx;

    /** 내 독서 기록 목록 (도서명 검색) */
    public Page<BookReportResponseDto> getBookReports(Long userId, int page, int size, String q) {
        Pageable pageable = PageRequests.of(page, size, LIST_SORT);
        String keyword = (q == null) ? "" : q.trim();

        Page<BookReport> result = keyword.isEmpty()
                ? bookReportRepository.findByUser_Id(userId, pageable)
                : bookReportRepository.findByUser_IdAndBookNameContainingIgnoreCase(userId, keyword, pageable);

        // 표지 서명 URL 은 한 번에 묶어서 발급
        Map<String, String> urls = thumbnailUrlResolver.resolveAll(
                result.stream().map(BookReport::getImagePath).toList());
        return result.map(b -> BookReportMapper.responseDto(b, urls.get(b.getImagePath())));
    }

    /** 독서 기록 단건 조회 */
    public BookReportResponseDto getBookReport(Long userId, Long id) {
        return toResponse(findMine(userId, id));
    }

    /** 독서 기록 생성 */
    public BookReportResponseDto create(Long userId, BookReportRequestDto req) {
        BookReport saved = tx.execute(status -> {
            memberGuard.requireCanCreate(userId, BookReport.class,
                    req.getMotive(), req.getPlot(), req.getRealization(), req.getImagePath());
            requireOwnedCover(userId, req.getImagePath(), null);
            BookReport created = bookReportRepository.save(BookReportMapper.createEntity(req, userId));
            uploadManagerService.markUsed(userId, REF_TYPE, created.getId(), req.getImagePath());
            return created;
        });
        log.info("독서 기록 생성 완료 id={}", saved.getId());
        return toResponse(saved);
    }

    /** 독서 기록 수정 */
    public BookReportResponseDto update(Long userId, Long id, BookReportRequestDto req) {
        BookReport updated = tx.execute(status -> {
            memberGuard.requireCanUpdate(userId, req.getMotive(), req.getPlot(), req.getRealization(), req.getImagePath());
            BookReport bookReport = findMine(userId, id);
            String oldPath = bookReport.getImagePath();
            requireOwnedCover(userId, req.getImagePath(), oldPath);

            BookReportMapper.updateEntity(bookReport, req);

            uploadManagerService.markUsed(userId, REF_TYPE, id, req.getImagePath());
            uploadManagerService.deleteRemovedOnUpdate(
                    userId,
                    REF_TYPE,
                    id,
                    isBlank(oldPath) ? List.of() : List.of(oldPath),
                    isBlank(req.getImagePath()) ? List.of() : List.of(req.getImagePath())
            );
            return bookReport;
        });
        log.info("독서 기록 수정 완료 id={}", id);
        return toResponse(updated);
    }

    /** 독서 기록 삭제 */
    @Transactional
    public void delete(Long userId, Long id) {
        memberGuard.requireMember(userId);
        BookReport bookReport = findMine(userId, id);

        uploadManagerService.deleteByRef(userId, REF_TYPE, bookReport.getId());
        bookReportRepository.delete(bookReport);
        log.info("독서 기록 삭제 성공 id={}", id);
    }

    /** 표지 이미지는 내가 업로드한 경로만 허용 (기존 표지 유지는 허용). 아니면 400 */
    private void requireOwnedCover(Long userId, String imagePath, String oldPath) {
        if (isBlank(imagePath)) return;
        uploadManagerService.requireOwnedPaths(userId, List.of(imagePath), isBlank(oldPath) ? List.of() : List.of(oldPath));
    }

    private BookReport findMine(Long userId, Long id) {
        return bookReportRepository.findByIdAndUser_Id(id, userId)
                .orElseThrow(() -> new NotFoundException("독서 기록을 찾을 수 없습니다."));
    }

    private BookReportResponseDto toResponse(BookReport b) {
        String path = b.getImagePath();
        if (isBlank(path)) return BookReportMapper.responseDto(b, null);
        return BookReportMapper.responseDto(b, thumbnailUrlResolver.resolveAll(List.of(path)).get(path));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
