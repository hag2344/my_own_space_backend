package com.nhs.myownspace.global.storage;

import com.nhs.myownspace.global.storage.model.UploadFolder;
import com.nhs.myownspace.global.storage.service.SupabaseStorageService;
import com.nhs.myownspace.global.storage.util.ImageType;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 HTTP 요청이 어떻게 나가는지 가짜 저장소 서버로 확인.
 * - Content-Type 은 판별한 이미지 형식
 * - 확장자는 사용자가 보낸 파일 이름이 아니라 판별한 형식 기준
 */
class SupabaseStorageUploadTest {

    HttpServer server;
    final AtomicReference<String> contentType = new AtomicReference<>();
    final AtomicReference<String> uri = new AtomicReference<>();
    final AtomicReference<byte[]> body = new AtomicReference<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            contentType.set(ex.getRequestHeaders().getFirst("Content-Type"));
            uri.set(ex.getRequestURI().getPath());
            body.set(ex.getRequestBody().readAllBytes());
            ex.sendResponseHeaders(200, -1);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void 판별한_형식의_Content_Type과_확장자로_파일_내용을_그대로_보낸다() {
        SupabaseStorageService storage = new SupabaseStorageService();
        ReflectionTestUtils.setField(storage, "supabaseUrl", "http://127.0.0.1:" + server.getAddress().getPort());
        ReflectionTestUtils.setField(storage, "serviceRoleKey", "test-key");
        ReflectionTestUtils.setField(storage, "bucket", "test-bucket");
        ReflectionTestUtils.setField(storage, "expiresIn", 3600);
        storage.init();

        byte[] png = new byte[20_000];
        System.arraycopy(ImageFileValidatorTest.PNG, 0, png, 0, ImageFileValidatorTest.PNG.length);
        var file = new MockMultipartFile("file", "photo.jpg.html", "text/html", png);

        String path = storage.uploadPrivate(UploadFolder.MYMEMORY, file, ImageType.PNG);

        assertThat(path).startsWith("mymemory/").endsWith(".png");
        assertThat(uri.get()).isEqualTo("/storage/v1/object/test-bucket/" + path);
        assertThat(contentType.get()).isEqualTo("image/png");
        assertThat(body.get()).isEqualTo(png);
    }
}
