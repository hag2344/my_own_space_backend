package com.nhs.myownspace.global.health;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 서버와 DB 상태, 배포된 커밋을 알려준다. 공개 주소이므로 그 외의 정보는 넣지 않는다.
 * 무료 서버(512MB)의 메모리를 아끼려고 Actuator 대신 필요한 것만 직접 만들었다.
 * Render 의 Health Check Path 로는 쓰지 않는다 (DB 장애 때 멀쩡한 서버까지 재시작된다)
 */
@RestController
public class HealthController {

    private final DatabaseHealth database;
    private final String commit;

    public HealthController(DatabaseHealth database, @Value("${RENDER_GIT_COMMIT:unknown}") String commit) {
        this.database = database;
        this.commit = commit;
    }

    @GetMapping("/api/health")
    public ResponseEntity<Map<String, String>> health() {
        boolean up = database.isUp();
        return ResponseEntity.status(up ? 200 : 503)
                .body(Map.of("status", up ? "UP" : "DOWN", "commit", commit));
    }
}
