package com.nhs.myownspace.diary.service;

import com.nhs.myownspace.diary.dto.DiaryMapper;
import com.nhs.myownspace.diary.dto.DiaryRequestDto;
import com.nhs.myownspace.diary.dto.DiaryResponseDto;
import com.nhs.myownspace.diary.entity.Diary;
import com.nhs.myownspace.diary.repository.DiaryRepository;
import com.nhs.myownspace.global.exception.NotFoundException;
import com.nhs.myownspace.global.util.PageRequests;
import com.nhs.myownspace.user.service.MemberGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DiaryService {

    private static final Sort LIST_SORT = Sort.by(
            Sort.Order.desc("todayDate"),
            Sort.Order.desc("updatedAt"),
            Sort.Order.desc("createdAt")
    );

    private final DiaryRepository diaryRepository;
    private final MemberGuard memberGuard;

    /** 내 일기 목록 (제목 검색) */
    public Page<DiaryResponseDto> getMyDiaries(Long userId, int page, int size, String q) {
        Pageable pageable = PageRequests.of(page, size, LIST_SORT);
        String keyword = (q == null) ? "" : q.trim();

        Page<Diary> result = keyword.isEmpty()
                ? diaryRepository.findByUser_Id(userId, pageable)
                : diaryRepository.findByUser_IdAndTitleContainingIgnoreCase(userId, keyword, pageable);

        return result.map(DiaryMapper::responseDto);
    }

    /** 일기 단건 조회 */
    public DiaryResponseDto getMyDiary(Long userId, Long id) {
        return DiaryMapper.responseDto(findMine(userId, id));
    }

    /** 일기 생성 */
    @Transactional
    public DiaryResponseDto create(Long userId, DiaryRequestDto req) {
        memberGuard.requireCanCreate(userId, Diary.class, req.getContent(), req.getTodayImportantWork(),
                req.getTodayKindWork(), req.getTodaySelfReflection(), req.getTomorrowWork());
        Diary saved = diaryRepository.save(DiaryMapper.createEntity(req, userId));
        return DiaryMapper.responseDto(saved);
    }

    /** 일기 수정 */
    @Transactional
    public DiaryResponseDto update(Long userId, Long id, DiaryRequestDto req) {
        memberGuard.requireCanUpdate(userId, req.getContent(), req.getTodayImportantWork(),
                req.getTodayKindWork(), req.getTodaySelfReflection(), req.getTomorrowWork());
        Diary diary = findMine(userId, id);
        DiaryMapper.updateEntity(diary, req);
        return DiaryMapper.responseDto(diary);
    }

    /** 일기 삭제 */
    @Transactional
    public void delete(Long userId, Long id) {
        diaryRepository.delete(findMine(userId, id));
    }

    private Diary findMine(Long userId, Long id) {
        return diaryRepository.findByIdAndUser_Id(id, userId)
                .orElseThrow(() -> new NotFoundException("일기를 찾을 수 없습니다."));
    }
}
