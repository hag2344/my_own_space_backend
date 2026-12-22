package com.nhs.myownspace.global.storage;

import com.nhs.myownspace.bookreport.entity.BookReport;
import com.nhs.myownspace.bookreport.repository.BookReportRepository;
import com.nhs.myownspace.global.storage.model.UploadedFile;
import com.nhs.myownspace.global.storage.model.UploadedFileRef;
import com.nhs.myownspace.global.storage.repository.UploadedFileRefRepository;
import com.nhs.myownspace.global.storage.repository.UploadedFileRepository;
import com.nhs.myownspace.mymemory.entity.MyMemory;
import com.nhs.myownspace.mymemory.repository.MyMemoryRepository;
import com.nhs.myownspace.mymemory.service.MyMemoryService;
import com.nhs.myownspace.support.TestAuth;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.repository.UserRepository;
import com.zaxxer.hikari.HikariDataSource;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 저장소(Supabase) 호출 방식 검증: 가짜 저장소 서버로 실제 HTTP 요청을 확인한다.
 * - 서명 URL 은 한 번에 묶어서 발급 (N+1 방지) + 짧게 재사용
 * - 저장소를 기다리는 동안 DB 연결을 붙잡지 않는다 (연결 풀은 5개뿐)
 * - 파일 삭제는 DB 커밋 후에만. 실패하면 정리 작업이 다시 시도할 수 있게 기록을 남긴다
 *
 * 커밋/롤백을 실제로 일으켜야 하므로 @Transactional 을 붙이지 않고 직접 정리한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAuth.class)
class StorageCallEfficiencyTest {

    static final FakeSupabase SUPABASE = new FakeSupabase();

    @DynamicPropertySource
    static void supabase(DynamicPropertyRegistry registry) {
        registry.add("supabase.url", SUPABASE::url);
    }

    @Autowired MockMvc mvc;
    @Autowired TestAuth auth;
    @Autowired UserRepository userRepository;
    @Autowired UploadedFileRepository uploadedFileRepository;
    @Autowired UploadedFileRefRepository uploadedFileRefRepository;
    @Autowired MyMemoryRepository myMemoryRepository;
    @Autowired BookReportRepository bookReportRepository;
    @Autowired MyMemoryService myMemoryService;
    @Autowired TransactionTemplate tx;
    @Autowired HikariDataSource dataSource;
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

    private static String newPath() {
        return "mymemory/" + UUID.randomUUID() + ".png";
    }

    private MyMemory memory(String path) {
        MyMemory m = myMemoryRepository.save(MyMemory.builder().user(me).title("t").contentHtml("<p>x</p>")
                .imagePathsJson("[\"" + path + "\"]").build());
        UploadedFile f = uploadedFileRepository.save(UploadedFile.builder().user(me).path(path).used(true)
                .refType("MYMEMORY").refId(m.getId()).build());
        uploadedFileRefRepository.save(UploadedFileRef.builder().file(f).refType("MYMEMORY").refId(m.getId()).build());
        return m;
    }

    private UploadedFile file(String path) {
        return uploadedFileRepository.findByUser_IdAndPathIn(me.getId(), List.of(path)).stream().findFirst().orElse(null);
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("5초 안에 처리되지 않음").isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    // ---------- 일괄 서명 ----------

    @Test
    void 목록_썸네일은_몇_개든_서명_요청_한_번으로_받는다() throws Exception {
        for (int i = 0; i < 5; i++) memory(newPath());

        mvc.perform(get("/api/mymemory").param("page", "0").param("size", "10").cookie(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].thumbnailUrl", hasSize(5)))
                .andExpect(jsonPath("$.data.items[*].thumbnailUrl",
                        everyItem(containsString(SUPABASE.url() + "/storage/v1/object/sign/test-bucket/mymemory/"))));

        assertThat(SUPABASE.count("SIGN")).isEqualTo(1);
    }

    @Test
    void 홈_화면은_추억과_독서기록_썸네일을_한_번에_서명한다() throws Exception {
        for (int i = 0; i < 3; i++) {
            memory(newPath());
            bookReportRepository.save(BookReport.builder().user(me).bookName("b").realization("r").imagePath(newPath()).build());
        }

        mvc.perform(get("/api/home/summary").cookie(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.latestMemories[*].thumbnailUrl", hasSize(3)))
                .andExpect(jsonPath("$.data.latestBookReports[*].thumbnailUrl", hasSize(3)));

        assertThat(SUPABASE.count("SIGN")).isEqualTo(1);
    }

    @Test
    void 방금_서명한_주소는_다시_요청하지_않고_재사용한다() throws Exception {
        memory(newPath());

        for (int i = 0; i < 2; i++) {
            mvc.perform(get("/api/mymemory").param("page", "0").param("size", "10").cookie(token))
                    .andExpect(jsonPath("$.data.items[*].thumbnailUrl", hasSize(1)));
        }

        assertThat(SUPABASE.count("SIGN")).isEqualTo(1);
    }

    @Test
    void 파일_하나가_없어도_나머지_썸네일은_나온다() throws Exception {
        String gone = newPath();
        memory(gone);
        memory(newPath());
        SUPABASE.missing.add(gone);

        mvc.perform(get("/api/mymemory").param("page", "0").param("size", "10").cookie(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(2)))
                .andExpect(jsonPath("$.data.items[?(@.thumbnailUrl != null)]", hasSize(1)));
    }

    // ---------- 저장소를 기다리는 동안 DB 연결을 붙잡지 않는다 ----------

    private AtomicInteger recordActiveConnections() {
        AtomicInteger max = new AtomicInteger(-1);
        SUPABASE.onRequest = () ->
                max.accumulateAndGet(dataSource.getHikariPoolMXBean().getActiveConnections(), Math::max);
        return max;
    }

    @Test
    void 조회와_저장의_서명_요청_중에는_DB_연결을_쓰지_않는다() throws Exception {
        memory(newPath());
        String path = newPath();
        uploadedFileRepository.save(UploadedFile.builder().user(me).path(path).used(false).build());
        AtomicInteger active = recordActiveConnections();

        mvc.perform(get("/api/mymemory").param("page", "0").param("size", "10").cookie(token)).andExpect(status().isOk());
        assertThat(active.get()).as("목록 조회").isZero();

        mvc.perform(post("/api/mymemory").cookie(token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"contentHtml\":\"<p>x</p>\",\"imagePaths\":[\"" + path + "\"]}"))
                .andExpect(status().isOk());
        assertThat(active.get()).as("저장").isZero();
        assertThat(file(path).isUsed()).isTrue();
    }

    @Test
    void 파일_업로드_중에는_DB_연결을_쓰지_않는다() throws Exception {
        AtomicInteger active = recordActiveConnections();

        mvc.perform(multipart("/api/uploads/image")
                        .file(new MockMultipartFile("file", "a.png", "image/png", ImageFileValidatorTest.PNG))
                        .param("folder", "MYMEMORY").cookie(token))
                .andExpect(status().isOk());

        assertThat(SUPABASE.count("UPLOAD")).isEqualTo(1);
        assertThat(active.get()).isZero();
    }

    // ---------- 파일 삭제는 커밋 후 ----------

    @Test
    void 글을_삭제하면_커밋된_뒤에_파일을_지운다() throws Exception {
        String path = newPath();
        long id = memory(path).getId();
        AtomicLong rowsAtDelete = new AtomicLong(-1);
        SUPABASE.onRequest = () -> rowsAtDelete.set(
                jdbc.queryForObject("select count(*) from my_memory where id = ?", Long.class, id));

        mvc.perform(delete("/api/mymemory/{id}", id).cookie(token)).andExpect(status().isOk());

        waitUntil(() -> file(path) == null);
        assertThat(SUPABASE.requests).containsExactly("DELETE " + path);
        assertThat(rowsAtDelete.get()).as("파일을 지우는 시점에는 글 삭제가 이미 커밋되어 있어야 한다").isZero();
    }

    @Test
    void 트랜잭션이_롤백되면_파일을_지우지_않는다() throws Exception {
        String path = newPath();
        long id = memory(path).getId();

        tx.executeWithoutResult(status -> {
            myMemoryService.delete(me.getId(), id);
            status.setRollbackOnly();
        });

        Thread.sleep(300); // 커밋 후 비동기 처리가 실행됐다면 드러날 시간
        assertThat(SUPABASE.count("DELETE")).isZero();
        assertThat(myMemoryRepository.existsById(id)).isTrue();
        assertThat(file(path).isUsed()).isTrue();
    }

    @Test
    void 파일_삭제가_실패하면_기록을_남겨_정리_작업이_다시_지운다() throws Exception {
        String path = newPath();
        long id = memory(path).getId();
        SUPABASE.failDeletes = true;

        mvc.perform(delete("/api/mymemory/{id}", id).cookie(token)).andExpect(status().isOk());
        waitUntil(() -> SUPABASE.count("DELETE") == 1);

        assertThat(file(path)).as("기록이 사라지면 파일이 영원히 남는다").isNotNull();
        assertThat(file(path).isUsed()).isFalse();

        SUPABASE.failDeletes = false;
        jdbc.update("update uploaded_file set created_at = timestamp '2020-01-01 00:00:00' where path = ?", path);
        mvc.perform(post("/api/cron/cleanup-unused-uploads").header("X-CRON-TOKEN", "test-cron-token"))
                .andExpect(status().isOk());

        assertThat(SUPABASE.count("DELETE")).isEqualTo(2);
        assertThat(file(path)).isNull();
    }
}
