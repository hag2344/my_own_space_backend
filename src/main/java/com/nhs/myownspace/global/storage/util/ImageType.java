package com.nhs.myownspace.global.storage.util;

import java.util.Arrays;
import java.util.Optional;

/**
 * 허용하는 이미지 형식. 파일 앞부분 바이트(magic bytes)로 판별한다.
 * SVG 는 스크립트를 담을 수 있어서 허용하지 않는다.
 */
public enum ImageType {
    PNG(".png", "image/png"),
    JPEG(".jpg", "image/jpeg"),
    GIF(".gif", "image/gif"),
    WEBP(".webp", "image/webp");

    /** 판별에 필요한 최소 바이트 수 */
    public static final int HEADER_SIZE = 12;

    private final String extension;
    private final String contentType;

    ImageType(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    public String extension() { return extension; }

    public String contentType() { return contentType; }

    public static Optional<ImageType> detect(byte[] h) {
        if (h == null) return Optional.empty();
        return Arrays.stream(values()).filter(t -> t.matches(h)).findFirst();
    }

    private boolean matches(byte[] h) {
        return switch (this) {
            case PNG -> startsWith(h, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
            case JPEG -> startsWith(h, 0, 0xFF, 0xD8, 0xFF);
            case GIF -> startsWith(h, 0, 'G', 'I', 'F', '8') && h.length > 5
                    && (h[4] == '7' || h[4] == '9') && h[5] == 'a';
            case WEBP -> startsWith(h, 0, 'R', 'I', 'F', 'F') && startsWith(h, 8, 'W', 'E', 'B', 'P');
        };
    }

    private static boolean startsWith(byte[] h, int offset, int... sig) {
        if (h.length < offset + sig.length) return false;
        for (int i = 0; i < sig.length; i++) {
            if ((h[offset + i] & 0xFF) != sig[i]) return false;
        }
        return true;
    }
}
