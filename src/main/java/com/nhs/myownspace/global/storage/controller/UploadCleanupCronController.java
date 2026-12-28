package com.nhs.myownspace.global.storage.controller;

import com.nhs.myownspace.auth.service.DemoAccountService;
import com.nhs.myownspace.global.security.SecretComparator;
import com.nhs.myownspace.global.storage.service.UploadManagerService;
import com.nhs.myownspace.user.service.OrphanCleaner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@Slf4j
@RestController
@RequestMapping("/api/cron")
@RequiredArgsConstructor
public class UploadCleanupCronController {

    private final UploadManagerService uploadManagerService;
    private final OrphanCleaner orphanCleaner;
    private final DemoAccountService demoAccountService;

    @Value("${cron.cleanup-token}")
    private String cleanupToken;

    /**
     * 기간이 지난 테스트 계정 정리 + 주인 없는 데이터 정리 + 이틀 이상 지난 used=false 이미지 정리
     * cron-job.org 에서 이 URL을 주기적으로 호출
     */
    @PostMapping("/cleanup-unused-uploads")
    public ResponseEntity<String> cleanupUnusedUploads(
            @RequestHeader(name = "X-CRON-TOKEN", required = false) String token
    ) {
        if (!SecretComparator.matches(cleanupToken, token)) {
            log.warn("[CronCleanup] invalid token");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("invalid token");
        }

        try {
            LocalDateTime cutoff = LocalDateTime.now().minusDays(2);
            log.info("[CronCleanup] start cutoff={}", cutoff);

            demoAccountService.deleteExpired();
            orphanCleaner.clean(); // 주인 없는 이미지는 바로 아래에서 파일까지 지워진다
            int total = uploadManagerService.cleanupUnusedBefore(cutoff);

            log.info("[CronCleanup] done deleted={}", total);
            return ResponseEntity.ok("deleted=" + total);

        } catch (Exception e) {
            log.error("[CronCleanup] unexpected failure", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("cron failed");
        }
    }
}