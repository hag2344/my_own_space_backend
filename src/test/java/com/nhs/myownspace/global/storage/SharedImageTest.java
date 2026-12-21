package com.nhs.myownspace.global.storage;

import com.jayway.jsonpath.JsonPath;
import com.nhs.myownspace.global.storage.model.UploadedFile;
import com.nhs.myownspace.global.storage.repository.UploadedFileRepository;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B6: 같은 이미지를 여러 글에서 쓸 때 (에디터에서 다른 글의 이미지를 복사해 붙여 넣은 경우 등)
 * 한 글을 지우거나 그 글에서 이미지를 빼도, 다른 글이 아직 쓰고 있으면 파일을 지우지 않는다.
 * 파일은 마지막으로 쓰던 글에서 떨어져 나갈 때만 지운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
class SharedImageTest {

    static final FakeSupabase SUPABASE = new FakeSupabase();

    @DynamicPropertySource
    static void supabase(DynamicPropertyRegistry registry) {
        registry.add("supabase.url", SUPABASE::url);
    }

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired UserRepository userRepository;
    @Autowired UploadedFileRepository uploadedFileRepository;
    @Autowired JdbcTemplate jdbc;

    User me;
    Cookie token;

    @BeforeEach
    void setUp() {
        SUPABASE.reset();
        me = auth.createUser("me");
        token = auth.accessCookie(me);
    }

    @AfterEach
    void cleanUp() {
        SUPABASE.reset();
        jdbc.update("delete from uploaded_file_ref where file_id in (select id from uploaded_file where user_id = ?)", me.getId());
        jdbc.update("delete from uploaded_file where user_id = ?", me.getId());
        jdbc.update("delete from my_memory where user_id = ?", me.getId());
        jdbc.update("delete from book_report where user_id = ?", me.getId());
        userRepository.deleteById(me.getId());
    }

    /** 임시 업로드된 상태의 이미지 (업로드 API 를 거친 직후와 같음) */
    private String uploaded() {
        String path = "mymemory/" + UUID.randomUUID() + ".png";
        uploadedFileRepository.save(UploadedFile.builder().user(me).path(path).used(false).build());
        return path;
    }

    private UploadedFile file(String path) {
        return uploadedFileRepository.findByUser_IdAndPathIn(me.getId(), List.of(path)).stream().findFirst().orElse(null);
    }

    private static String memoryJson(String... paths) {
        StringBuilder html = new StringBuilder("<p>x</p>");
        StringBuilder list = new StringBuilder();
        for (String p : paths) {
            html.append("<img src=\\\"").append(p).append("\\\">");
            list.append(list.isEmpty() ? "" : ",").append('"').append(p).append('"');
        }
        return "{\"title\":\"t\",\"contentHtml\":\"" + html + "\",\"imagePaths\":[" + list + "]}";
    }

    private long createMemory(String... paths) throws Exception {
        String body = mvc.perform(post("/api/mymemory").cookie(token)
                        .contentType(MediaType.APPLICATION_JSON).content(memoryJson(paths)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private void updateMemory(long id, String... paths) throws Exception {
        mvc.perform(put("/api/mymemory/{id}", id).cookie(token)
                        .contentType(MediaType.APPLICATION_JSON).content(memoryJson(paths)))
                .andExpect(status().isOk());
    }

    private void deleteMemory(long id) throws Exception {
        mvc.perform(delete("/api/mymemory/{id}", id).cookie(token)).andExpect(status().isOk());
    }

    private long createBookReport(String coverPath) throws Exception {
        String body = mvc.perform(post("/api/bookreport").cookie(token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookName\":\"b\",\"realization\":\"r\",\"imagePath\":\"" + coverPath + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("5초 안에 처리되지 않음").isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    private static List<String> deletes() {
        return SUPABASE.requests.stream().filter(r -> r.startsWith("DELETE")).toList();
    }

    /** 커밋 후 비동기 삭제가 실행됐다면 드러날 시간 */
    private static void settle() throws InterruptedException {
        Thread.sleep(300);
    }

    @Test
    void 두_글에서_쓰는_이미지는_나중_글을_지워도_남아_있다() throws Exception {
        String shared = uploaded();
        long first = createMemory(shared);
        long second = createMemory(shared);   // 첫 글의 이미지를 복사해 붙여 넣음

        deleteMemory(second);
        settle();

        assertThat(SUPABASE.count("DELETE")).isZero();
        assertThat(file(shared)).isNotNull();
        assertThat(file(shared).isUsed()).isTrue();
        mvc.perform(get("/api/mymemory/{id}", first).cookie(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imagePaths[0]").value(shared))
                .andExpect(jsonPath("$.data.thumbnailUrl", containsString("/object/sign/test-bucket/" + shared)));
    }

    @Test
    void 두_글에서_쓰는_이미지는_먼저_쓴_글을_지워도_남아_있다() throws Exception {
        String shared = uploaded();
        long first = createMemory(shared);
        createMemory(shared);

        deleteMemory(first);
        settle();

        assertThat(SUPABASE.count("DELETE")).isZero();
        assertThat(file(shared).isUsed()).isTrue();
    }

    @Test
    void 이미지를_쓰던_글이_모두_사라지면_그때_파일을_지운다() throws Exception {
        String shared = uploaded();
        long first = createMemory(shared);
        long second = createMemory(shared);

        deleteMemory(second);
        deleteMemory(first);

        waitUntil(() -> file(shared) == null);
        assertThat(deletes()).containsExactly("DELETE " + shared);
    }

    @Test
    void 한_글에서_이미지를_빼도_다른_글이_쓰고_있으면_남아_있다() throws Exception {
        String shared = uploaded();
        long first = createMemory(shared);
        createMemory(shared);

        updateMemory(first);   // 첫 글에서 이미지를 뺌
        settle();

        assertThat(SUPABASE.count("DELETE")).isZero();
        assertThat(file(shared).isUsed()).isTrue();
    }

    @Test
    void 나중_글에서_이미지를_빼면_먼저_쓴_글을_지울_때_파일도_지운다() throws Exception {
        String shared = uploaded();
        long first = createMemory(shared);
        long second = createMemory(shared);

        updateMemory(second);
        settle();
        assertThat(SUPABASE.count("DELETE")).as("첫 글이 아직 쓰고 있음").isZero();

        deleteMemory(first);
        waitUntil(() -> file(shared) == null);
        assertThat(deletes()).containsExactly("DELETE " + shared);
    }

    @Test
    void 추억_이미지를_독서기록_표지로_써도_추억을_지울_때_남아_있다() throws Exception {
        String shared = uploaded();
        long memory = createMemory(shared);
        long report = createBookReport(shared);

        deleteMemory(memory);
        settle();

        assertThat(SUPABASE.count("DELETE")).isZero();
        mvc.perform(get("/api/bookreport/{id}", report).cookie(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.thumbnailUrl", containsString(shared)));
    }

    @Test
    void 같은_글을_여러_번_저장해도_그_글을_지우면_파일을_지운다() throws Exception {
        String path = uploaded();
        long id = createMemory(path);
        updateMemory(id, path);
        updateMemory(id, path);

        deleteMemory(id);

        waitUntil(() -> file(path) == null);
        assertThat(deletes()).containsExactly("DELETE " + path);
    }
}
