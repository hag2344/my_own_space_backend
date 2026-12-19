package com.nhs.myownspace.global.storage.util;

import com.nhs.myownspace.global.exception.BadRequestException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

/**
 * 업로드 이미지 검사.
 * 파일 이름(확장자)은 믿지 않고, 실제 내용의 앞부분 바이트로 형식을 판별한다.
 */
public final class ImageFileValidator {

    public static final long MAX_BYTES = 10L * 1024 * 1024;

    private ImageFileValidator() {}

    /** 허용된 이미지면 그 형식을, 아니면 BadRequestException */
    public static ImageType validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("파일이 비었습니다.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BadRequestException("파일이 너무 큽니다(최대 10MB).");
        }
        return ImageType.detect(readHeader(file))
                .orElseThrow(() -> new BadRequestException("지원하지 않는 파일 형식입니다(png/jpg/webp/gif)."));
    }

    private static byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(ImageType.HEADER_SIZE);
        } catch (IOException e) {
            throw new BadRequestException("파일을 읽을 수 없습니다.");
        }
    }
}
