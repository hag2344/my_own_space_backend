package com.nhs.myownspace.global.storage.service;

import com.nhs.myownspace.global.storage.service.UploadManagerService.UploadsReleasedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 글 수정/삭제가 커밋된 뒤에 파일을 지운다.
 * 별도 스레드에서 실행해 사용자 응답과 DB 연결이 저장소 응답을 기다리지 않게 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReleasedUploadCleaner {

    private final UploadManagerService uploadManagerService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReleased(UploadsReleasedEvent event) {
        try {
            uploadManagerService.purgeReleased(event.fileIds());
        } catch (Exception e) {
            // 미사용 기록이 남아 있으므로 정리 작업(cron)이 다시 시도한다
            log.warn("[UploadCleaner] 파일 삭제 실패, 정리 작업에서 재시도 count={}", event.fileIds().size(), e);
        }
    }
}
