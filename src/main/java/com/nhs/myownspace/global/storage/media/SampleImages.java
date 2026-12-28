package com.nhs.myownspace.global.storage.media;

import java.util.regex.Pattern;

/**
 * 테스트 계정의 예시 글에 쓰는 그림. 저장소가 아니라 사이트(프론트 public/samples)에 있어서
 * 주소를 서명할 필요가 없고, 테스트 계정이 늘어도 저장 공간을 쓰지 않는다.
 */
public final class SampleImages {

    private static final Pattern PATH = Pattern.compile("/samples/[a-z0-9-]+\\.svg");

    private SampleImages() {}

    public static boolean isSample(String path) {
        return path != null && PATH.matcher(path).matches();
    }
}
