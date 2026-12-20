package com.nhs.myownspace.global.storage;

import com.nhs.myownspace.global.storage.service.UploadManagerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 외부 cron 이 호출하는 정리 API 의 토큰 검사 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class UploadCleanupCronTest {

    private static final String URL = "/api/cron/cleanup-unused-uploads";

    @Autowired MockMvc mvc;
    @MockitoBean UploadManagerService uploadManagerService;

    @Test
    void 올바른_토큰이면_정리를_실행한다() throws Exception {
        when(uploadManagerService.cleanupUnusedBefore(any())).thenReturn(3);

        mvc.perform(post(URL).header("X-CRON-TOKEN", "test-cron-token"))
                .andExpect(status().isOk())
                .andExpect(content().string("deleted=3"));
    }

    @Test
    void 토큰이_틀리면_401이고_받은_값을_로그에_남기지_않는다(CapturedOutput output) throws Exception {
        mvc.perform(post(URL).header("X-CRON-TOKEN", "almost-right-secret"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(uploadManagerService);
        assertThat(output.getAll()).doesNotContain("almost-right-secret");
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        mvc.perform(post(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(uploadManagerService);
    }

    @Test
    void 실패해도_내부_오류_내용을_응답에_담지_않는다() throws Exception {
        when(uploadManagerService.cleanupUnusedBefore(any()))
                .thenThrow(new IllegalStateException("jdbc:postgresql://internal-host"));

        mvc.perform(post(URL).header("X-CRON-TOKEN", "test-cron-token"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string("cron failed"));
    }
}
