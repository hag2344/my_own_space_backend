package com.nhs.myownspace.global.exception;

import com.nhs.myownspace.diary.entity.Diary;
import com.nhs.myownspace.diary.repository.DiaryRepository;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 잘못된 요청에 서버가 "정확한 상태 코드 + 공통 응답 형식"으로 답하는지 검증.
 * 공통 응답 형식: { success:false, data:null, message:"..." }
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
@Transactional
class ApiErrorHandlingTest {

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired DiaryRepository diaryRepository;

    private User me;
    private Cookie token;

    @BeforeEach
    void login() {
        me = auth.createUser("me");
        token = auth.accessCookie(me);
    }

    private static String diaryJson(String title, String todayDate, String content) {
        return """
                {"title":"%s","todayDate":"%s","weatherId":1,"content":"%s"}
                """.formatted(title, todayDate, content);
    }

    @Nested
    @DisplayName("400 Bad Request: 요청이 잘못된 경우")
    class BadRequest {

        @Test
        void 필수값이_비어있으면_400과_필드_안내_메시지() throws Exception {
            mvc.perform(post("/api/diary").cookie(token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(diaryJson("", "2026-12-16", "내용")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message", containsString("제목")));
        }

        @Test
        void 제목이_100자를_넘으면_400() throws Exception {
            String longTitle = "가".repeat(101);
            mvc.perform(post("/api/schedule").cookie(token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"%s","startDate":"2026-12-16T09:00","endDate":"2026-12-16T10:00","allDay":false}
                                    """.formatted(longTitle)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        void 날짜_형식이_틀리면_500이_아니라_400() throws Exception {
            mvc.perform(post("/api/diary").cookie(token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(diaryJson("제목", "2026/12/16", "내용")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        void JSON이_깨져있으면_400() throws Exception {
            mvc.perform(post("/api/diary").cookie(token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\": "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        void id_자리에_숫자가_아닌_값이면_400() throws Exception {
            mvc.perform(get("/api/diary/abc").cookie(token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        void 이름만_이미지인_가짜_파일_업로드는_400() throws Exception {
            var file = new MockMultipartFile("file", "note.png", "image/png", "hello".getBytes());
            mvc.perform(multipart("/api/uploads/image").file(file).param("folder", "MYMEMORY").cookie(token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }
    }

    @Nested
    @DisplayName("401 / 404: 인증 없음, 대상 없음")
    class AuthAndNotFound {

        @Test
        void 로그인_없이_보호된_API를_부르면_401과_JSON_응답() throws Exception {
            mvc.perform(get("/api/diary"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        void 로그인_없이_업로드하면_401() throws Exception {
            var file = new MockMultipartFile("file", "a.png", "image/png", new byte[]{1});
            mvc.perform(multipart("/api/uploads/image").file(file).param("folder", "MYMEMORY"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void 없는_일기를_수정하면_404() throws Exception {
            mvc.perform(put("/api/diary/{id}", 999_999).cookie(token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(diaryJson("제목", "2026-12-16", "내용")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        void 없는_일기를_삭제하면_404() throws Exception {
            mvc.perform(delete("/api/diary/{id}", 999_999).cookie(token))
                    .andExpect(status().isNotFound());
        }

        @Test
        void 없는_API_경로는_404() throws Exception {
            mvc.perform(get("/api/not-exists").cookie(token))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));
        }
    }

    @Nested
    @DisplayName("목록 조회 페이지 파라미터 보호")
    class Paging {

        @Test
        void size를_아주_크게_요청해도_최대_50개까지만_돌려준다() throws Exception {
            IntStream.range(0, 55).forEach(i -> diaryRepository.save(Diary.builder()
                    .user(me).title("d" + i).todayDate(LocalDate.of(2026, 12, 16)).content("c").build()));

            mvc.perform(get("/api/diary").param("size", "100000").cookie(token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(50));
        }

        @Test
        void 음수_페이지는_첫_페이지로_처리한다() throws Exception {
            mvc.perform(get("/api/diary").param("page", "-1").cookie(token))
                    .andExpect(status().isOk());
        }
    }
}
