package com.nhs.myownspace.global.storage;

import com.nhs.myownspace.global.exception.BadRequestException;
import com.nhs.myownspace.global.storage.util.ImageFileValidator;
import com.nhs.myownspace.global.storage.util.ImageType;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 업로드 이미지 검사: 파일 이름(확장자)이 아니라 실제 내용(앞부분 바이트)으로 형식을 판단한다.
 */
class ImageFileValidatorTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1};
    static final byte[] GIF = "GIF89a\u0001\u0000\u0001\u0000\u0000\u0000".getBytes(StandardCharsets.ISO_8859_1);
    static final byte[] WEBP = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);

    private static MockMultipartFile file(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "application/octet-stream", bytes);
    }

    @Test
    void 실제_내용으로_형식을_판단한다() {
        assertThat(ImageFileValidator.validate(file("a.png", PNG))).isEqualTo(ImageType.PNG);
        assertThat(ImageFileValidator.validate(file("a.jpg", JPEG))).isEqualTo(ImageType.JPEG);
        assertThat(ImageFileValidator.validate(file("a.gif", GIF))).isEqualTo(ImageType.GIF);
        assertThat(ImageFileValidator.validate(file("a.webp", WEBP))).isEqualTo(ImageType.WEBP);
    }

    @Test
    void 확장자가_달라도_내용이_이미지면_내용_기준() {
        assertThat(ImageFileValidator.validate(file("photo.jpg", PNG))).isEqualTo(ImageType.PNG);
        assertThat(ImageType.PNG.extension()).isEqualTo(".png");
        assertThat(ImageType.PNG.contentType()).isEqualTo("image/png");
    }

    @Test
    void 이름만_png로_바꾼_다른_파일은_거부한다() {
        assertThatThrownBy(() -> ImageFileValidator.validate(file("evil.png", "<html><script>".getBytes())))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void SVG는_스크립트를_담을_수_있어_거부한다() {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"alert(1)\"/>".getBytes();
        assertThatThrownBy(() -> ImageFileValidator.validate(file("a.svg", svg)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void 빈_파일과_10MB_초과는_거부한다() {
        assertThatThrownBy(() -> ImageFileValidator.validate(file("a.png", new byte[0])))
                .isInstanceOf(BadRequestException.class);

        byte[] big = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertThatThrownBy(() -> ImageFileValidator.validate(file("big.png", big)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("10MB");
    }
}
