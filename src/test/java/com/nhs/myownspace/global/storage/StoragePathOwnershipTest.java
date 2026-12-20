package com.nhs.myownspace.global.storage;

import com.nhs.myownspace.global.storage.model.UploadedFile;
import com.nhs.myownspace.global.storage.repository.UploadedFileRepository;
import com.nhs.myownspace.global.storage.service.SupabaseStorageService;
import com.nhs.myownspace.mymemory.repository.MyMemoryRepository;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 저장소 경로 소유 검증(저장소 IDOR 방지) + 저장 시 HTML 정화.
 * - 글에 붙일 수 있는 이미지는 "내가 업로드한 경로"뿐이다.
 * - 서버는 내 글에 등록된 경로만 서명 URL로 바꿔 준다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
@Transactional
class StoragePathOwnershipTest {

    static final String SIGN = "https://test.supabase.co/storage/v1/object/sign/test-bucket/";

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired UploadedFileRepository uploadedFileRepository;
    @Autowired MyMemoryRepository myMemoryRepository;

    @MockitoBean SupabaseStorageService storageService;

    User me;
    User other;
    Cookie myToken;

    @BeforeEach
    void setUp() {
        me = auth.createUser("me");
        other = auth.createUser("other");
        myToken = auth.accessCookie(me);
        given(storageService.createSignedUrls(anyCollection())).willAnswer(inv -> inv.<Collection<String>>getArgument(0).stream()
                .collect(Collectors.toMap(p -> p, p -> SIGN + p + "?token=fresh")));
    }

    private void uploaded(User owner, String path) {
        uploadedFileRepository.save(UploadedFile.builder().user(owner).path(path).used(false).build());
    }

    private static String memoryJson(String html, String... paths) {
        String list = paths.length == 0 ? "" : "\"" + String.join("\",\"", paths) + "\"";
        return "{\"title\":\"t\",\"contentHtml\":" + quote(html) + ",\"imagePaths\":[" + list + "]}";
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String bookJson(String imagePath) {
        return "{\"bookName\":\"b\",\"realization\":\"r\",\"imagePath\":" + (imagePath == null ? "null" : quote(imagePath)) + "}";
    }

    // ---------- 독서 기록 표지 ----------

    @Test
    void 남이_업로드한_경로를_표지로_쓰면_400() throws Exception {
        uploaded(other, "bookreport/others.png");

        mvc.perform(post("/api/bookreport").cookie(myToken)
                        .contentType(MediaType.APPLICATION_JSON).content(bookJson("bookreport/others.png")))
                .andExpect(status().isBadRequest());

        verify(storageService, never()).createSignedUrls(argThat(p -> p != null && p.contains("bookreport/others.png")));
    }

    @Test
    void 업로드_기록이_없는_경로도_400() throws Exception {
        mvc.perform(post("/api/bookreport").cookie(myToken)
                        .contentType(MediaType.APPLICATION_JSON).content(bookJson("bookreport/guessed.png")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 내가_업로드한_경로는_표지로_쓸_수_있다() throws Exception {
        uploaded(me, "bookreport/mine.png");

        mvc.perform(post("/api/bookreport").cookie(myToken)
                        .contentType(MediaType.APPLICATION_JSON).content(bookJson("bookreport/mine.png")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.thumbnailUrl").value(SIGN + "bookreport/mine.png?token=fresh"));
    }

    @Test
    void 표지_없이도_저장된다() throws Exception {
        mvc.perform(post("/api/bookreport").cookie(myToken)
                        .contentType(MediaType.APPLICATION_JSON).content(bookJson(null)))
                .andExpect(status().isOk());
    }

    // ---------- 추억(HTML 본문) ----------

    @Test
    void 남이_업로드한_경로를_이미지_목록에_넣으면_400() throws Exception {
        uploaded(other, "mymemory/others.png");

        mvc.perform(post("/api/mymemory").cookie(myToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memoryJson("<p>x</p>", "mymemory/others.png")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 본문에_숨긴_남의_저장소_이미지는_서명하지_않고_제거한다() throws Exception {
        uploaded(me, "mymemory/mine.png");
        String html = "<p>hi</p>"
                + "<img src=\"" + SIGN + "mymemory/mine.png?token=old\">"
                // imagePaths 에는 없지만 본문에만 넣은 남의 경로 (호스트도 위조)
                + "<img src=\"https://evil.example/object/sign/test-bucket/mymemory/others.png\">";

        mvc.perform(post("/api/mymemory").cookie(myToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memoryJson(html, "mymemory/mine.png")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.contentHtml").value(containsString(SIGN + "mymemory/mine.png?token=fresh")))
                .andExpect(jsonPath("$.data.contentHtml").value(not(containsString("others.png"))));

        verify(storageService, never()).createSignedUrls(argThat(p -> p != null && p.contains("mymemory/others.png")));
    }

    @Test
    void 저장할_때_본문의_스크립트를_제거해서_DB에_넣는다() throws Exception {
        String html = "<p onclick=\"steal()\">hi</p><img src=\"x\" onerror=\"alert(1)\"><script>alert(2)</script><a href=\"javascript:alert(3)\">a</a>";

        String body = mvc.perform(post("/api/mymemory").cookie(myToken)
                        .contentType(MediaType.APPLICATION_JSON).content(memoryJson(html)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        long id = com.jayway.jsonpath.JsonPath.<Number>read(body, "$.data.id").longValue();
        String stored = myMemoryRepository.findById(id).orElseThrow().getContentHtml();
        assertThat(stored).doesNotContain("onclick", "onerror", "script", "javascript", "alert");
        assertThat(stored).contains("<p>hi</p>");
    }

    @Test
    void 예전에_정화_없이_저장된_글도_조회할_때_정화해서_내려준다() throws Exception {
        var legacy = myMemoryRepository.save(com.nhs.myownspace.mymemory.entity.MyMemory.builder()
                .user(me).title("old").contentHtml("<p>ok</p><img src=\"x\" onerror=\"alert(1)\">").imagePathsJson("[]").build());

        mvc.perform(get("/api/mymemory/{id}", legacy.getId()).cookie(myToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.contentHtml").value(not(containsString("onerror"))))
                .andExpect(jsonPath("$.data.contentHtml").value(containsString("<p>ok</p>")));
    }
}
