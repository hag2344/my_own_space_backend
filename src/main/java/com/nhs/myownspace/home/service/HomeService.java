package com.nhs.myownspace.home.service;

import com.nhs.myownspace.global.storage.media.ThumbnailUrlResolver;
import com.nhs.myownspace.home.dto.*;
import com.nhs.myownspace.mymemory.dto.MyMemoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import com.nhs.myownspace.bookreport.entity.BookReport;
import com.nhs.myownspace.bookreport.repository.BookReportRepository;
import com.nhs.myownspace.diary.entity.Diary;
import com.nhs.myownspace.diary.repository.DiaryRepository;
import com.nhs.myownspace.mymemory.entity.MyMemory;
import com.nhs.myownspace.mymemory.repository.MyMemoryRepository;
import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.schedule.repository.ScheduleRepository;
import com.nhs.myownspace.home.dto.HomeMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 홈 요약. 조회마다 DB 연결을 바로 돌려주고, 썸네일 서명(저장소 HTTP 호출)은 마지막에 한 번만 한다 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomeService {

    private final ScheduleRepository scheduleRepository;
    private final DiaryRepository diaryRepository;
    private final MyMemoryRepository myMemoryRepository;
    private final BookReportRepository bookReportRepository;
    private final ThumbnailUrlResolver thumbnailUrlResolver;
    private final Clock clock; // 서비스 기준 시간대(Asia/Seoul) — TimeConfig

    /**
     * 홈 화면 메뉴 요약 정보 조회
     */
    public HomeSummaryResponseDto getSummary(Long userId) {

        // 서버(UTC)가 아니라 서비스 시간대 기준 "오늘"
        LocalDate today = LocalDate.now(clock);
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.atTime(LocalTime.MAX);


        // 1) 오늘 일정: start <= today <= end
        int todayCount = scheduleRepository.countOverlappingDay(userId,startOfDay, endOfDay);
        List<Schedule> todayTop3 = scheduleRepository.findTodayTop3(userId,startOfDay, endOfDay, PageRequest.of(0, 3));
        // 2) 오늘 일기(있으면 1개)
        Diary todayDiary = diaryRepository.findTopByUser_IdAndTodayDateOrderByCreatedAtDesc(userId,today).orElse(null);

        // 3) 최신 내추억 3개
        List<MyMemory> memories = myMemoryRepository.findTop3ByUser_IdOrderByCreatedAtDesc(userId);

        // 4) 최신 독서기록 3개
        List<BookReport> books = bookReportRepository.findTop3ByUser_IdOrderByCreatedAtDesc(userId);

        // 5) 썸네일 서명 URL 은 한 번에 묶어서 발급
        List<String> thumbnailPaths = new ArrayList<>();
        memories.forEach(m -> thumbnailPaths.add(memoryThumbnailPath(m)));
        books.forEach(b -> thumbnailPaths.add(b.getImagePath()));
        Map<String, String> urls = thumbnailUrlResolver.resolveAll(thumbnailPaths);

        return HomeSummaryResponseDto.builder()
                .todayScheduleCount(todayCount)
                .todaySchedules(todayTop3.stream().map(HomeMapper::toScheduleDto).toList())
                .todayDiary(todayDiary != null ? HomeMapper.toDiaryDto(todayDiary) : null)
                .latestMemories(
                        memories.stream()
                                .map(m -> HomeMapper.toMemoryDto(m, urls.get(memoryThumbnailPath(m))))
                                .toList()
                        )
                .latestBookReports(
                        books.stream()
                                .map(b -> HomeMapper.toBookDto(b, urls.get(b.getImagePath())))
                                .toList()
                )
                .build();
    }

    private static String memoryThumbnailPath(MyMemory m) {
        return ThumbnailUrlResolver.firstPath(MyMemoryMapper.fromJson(m.getImagePathsJson()));
    }
}
