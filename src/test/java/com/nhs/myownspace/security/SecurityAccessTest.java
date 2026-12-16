package com.nhs.myownspace.security;

import com.nhs.myownspace.diary.entity.Diary;
import com.nhs.myownspace.diary.repository.DiaryRepository;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 필터 체인(JwtAuthenticationFilter + SecurityConfig)을 통과하는 접근 제어 테스트.
 * - 인증은 운영과 동일하게 쿠키(token)로 한다.
 * - 각 테스트는 @Transactional 로 끝나면 롤백된다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
@Transactional
class SecurityAccessTest {

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired DiaryRepository diaryRepository;

    private Diary diaryOf(User owner, String title) {
        return diaryRepository.save(Diary.builder()
                .user(owner)
                .title(title)
                .todayDate(LocalDate.of(2026, 12, 16))
                .content("content")
                .build());
    }

    @Nested
    @DisplayName("현재 동작")
    class CurrentBehavior {

        @Test
        void 공개_경로는_로그인_없이_접근된다() throws Exception {
            mvc.perform(get("/api/auth/server/state"))
                    .andExpect(status().isOk());
        }

        @Test
        void 로그인_확인_API는_쿠키가_없으면_401() throws Exception {
            mvc.perform(get("/api/auth/check"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void 보호된_API는_쿠키가_없으면_현재는_403을_준다() throws Exception {
            // 개선 목표는 401 (아래 Target 참고)
            mvc.perform(get("/api/diary"))
                    .andExpect(status().isForbidden());
        }

        @Test
        void 로그인한_사용자는_자기_일기_목록만_본다() throws Exception {
            User me = auth.createUser("me");
            User other = auth.createUser("other");
            diaryOf(me, "내 일기");
            diaryOf(other, "남의 일기");

            mvc.perform(get("/api/diary").cookie(auth.accessCookie(me)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items[0].title").value("내 일기"));
        }

        @Test
        void 남의_일기를_id로_조회하면_404_IDOR_방지() throws Exception {
            User me = auth.createUser("me");
            User other = auth.createUser("other");
            Diary othersDiary = diaryOf(other, "남의 일기");

            mvc.perform(get("/api/diary/{id}", othersDiary.getId()).cookie(auth.accessCookie(me)))
                    .andExpect(status().isNotFound());
        }
    }

    /**
     * TDD 대기 테스트: 해당 개선 작업을 시작할 때 @Disabled를 지우고 RED → GREEN.
     */
    @Nested
    @DisplayName("개선 목표")
    class Target {

        @Test
        @Disabled("quick-wins: AuthenticationEntryPoint 추가 후 활성화")
        void 보호된_API는_쿠키가_없으면_401() throws Exception {
            mvc.perform(get("/api/diary"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @Disabled("auth-hardening: 토큰 종류 구분 후 활성화")
        void refresh_토큰을_access_쿠키에_넣어도_인증되면_안_된다() throws Exception {
            User me = auth.createUser("me");
            var refreshAsAccess = new jakarta.servlet.http.Cookie("token", auth.refreshCookie(me).getValue());

            mvc.perform(get("/api/diary").cookie(refreshAsAccess))
                    .andExpect(status().isUnauthorized());
        }
    }
}
