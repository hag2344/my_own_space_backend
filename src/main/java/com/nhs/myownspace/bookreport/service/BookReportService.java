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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BookReportService {

    private static final String REF_TYPE = "BOOKREPORT";
    private static final Sort LIST_SORT = Sort.by(
            Sort.Order.desc("createdAt"),
            Sort.Order.desc("updatedAt")
    );

    private final BookReportRepository bookReportRepository;
    private final UploadManagerService uploadManagerService;
    private final ThumbnailUrlResolver thumbnailUrlResolver;

    /** 내 독서 기록 목록 (도서명 검색) */
    public Page<BookReportResponseDto> getBookReports(Long userId, int page, int size, String q) {
        Pageable pageable = PageRequests.of(page, size, LIST_SORT);
        String keyword = (q == null) ? "" : q.trim();

        Page<BookReport> result = keyword.isEmpty()
                ? bookReportRepository.findByUser_Id(userId, pageable)
                : bookReportRepository.findByUser_IdAndBookNameContainingIgnoreCase(userId, keyword, pageable);

        return result.map(this::toResponse);
    }

    /** 독서 기록 단건 조회 */
    public BookReportResponseDto getBookReport(Long userId, Long id) {
        return toResponse(findMine(userId, id));
    }

    /** 독서 기록 생성 */
    @Transactional
    public BookReportResponseDto create(Long userId, BookReportRequestDto req) {
        requireOwnedCover(userId, req.getImagePath(), null);
        BookReport saved = bookReportRepository.save(BookReportMapper.createEntity(req, userId));
        log.info("독서 기록 생성 완료 id={}", saved.getId());

        uploadManagerService.markUsed(userId, REF_TYPE, saved.getId(), req.getImagePath());

        return toResponse(saved);
    }

    /** 독서 기록 수정 */
    @Transactional
    public BookReportResponseDto update(Long userId, Long id, BookReportRequestDto req) {
        BookReport bookReport = findMine(userId, id);
        String oldPath = bookReport.getImagePath();
        requireOwnedCover(userId, req.getImagePath(), oldPath);

        BookReportMapper.updateEntity(bookReport, req);
        log.info("독서 기록 수정 완료 id={}", id);

        uploadManagerService.markUsed(userId, REF_TYPE, id, req.getImagePath());
        uploadManagerService.deleteRemovedOnUpdate(
                userId,
                REF_TYPE,
                id,
                isBlank(oldPath) ? List.of() : List.of(oldPath),
                isBlank(req.getImagePath()) ? List.of() : List.of(req.getImagePath())
        );

        return toResponse(bookReport);
    }

    /** 독서 기록 삭제 */
    @Transactional
    public void delete(Long userId, Long id) {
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
        return BookReportMapper.responseDto(b, thumbnailUrlResolver.resolveOrNull(b.getImagePath()));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
