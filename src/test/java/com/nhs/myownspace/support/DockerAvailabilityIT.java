package com.nhs.myownspace.support;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.testcontainers.DockerClientFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 안전장치: CI(GitHub Actions, 환경변수 CI=true)에서는 Docker가 반드시 있어야 한다.
 *
 * 통합 테스트는 로컬 편의를 위해 Docker가 없으면 조용히 skip 되는데(disabledWithoutDocker),
 * CI에서까지 skip 되면 "초록색이지만 실제로는 아무것도 검증하지 않은" 상태가 된다.
 * 이 테스트가 그 상황을 실패로 드러낸다.
 */
@Tag("integration")
@EnabledIfEnvironmentVariable(named = "CI", matches = "true")
class DockerAvailabilityIT {

    @Test
    void CI에서는_Docker를_사용할_수_있어야_한다() {
        assertThat(DockerClientFactory.instance().isDockerAvailable())
                .as("CI에서 Testcontainers가 Docker에 연결하지 못했습니다. 통합 테스트가 skip 되지 않도록 원인을 확인하세요 (Testcontainers/Docker API 버전 등).")
                .isTrue();
    }
}
