package com.nhs.myownspace.support;

import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 실제 PostgreSQL(Supabase와 같은 DB 엔진)에서 돌리는 통합 테스트의 공통 부모.
 * - 실행: ./gradlew integrationTest
 * - Docker가 없으면 자동으로 skip (disabledWithoutDocker). CI에서는 DockerAvailabilityIT 가 실패로 잡아낸다
 * - 스키마는 운영과 같은 방식(Flyway 마이그레이션 + ddl-auto=validate)으로 만든다
 *
 * 컨테이너는 "싱글톤"으로 한 번만 띄워 모든 테스트 클래스가 공유한다.
 * (@Container 로 두면 클래스가 끝날 때마다 컨테이너가 종료되는데, Spring 은 캐시된 컨텍스트로
 *  이미 종료된 DB 에 접속하려 해서 두 번째 클래스부터 실패한다. 종료는 Testcontainers(Ryuk)가 JVM 종료 시 처리)
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
        // 운영과 똑같이: Flyway 로 스키마 생성 → Hibernate 는 검증만
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
public abstract class IntegrationTestSupport {

    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    static {
        // Docker 가 없으면 띄우지 않는다 (그 경우 테스트는 disabledWithoutDocker 로 skip)
        if (DockerClientFactory.instance().isDockerAvailable()) {
            POSTGRES.start();
        }
    }
}
