package com.nhs.myownspace.global.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 토큰 같은 비밀값 비교. 앞에서부터 몇 글자가 맞았는지 응답 시간으로 추측할 수 없게 한다.
 */
public final class SecretComparator {

    private SecretComparator() {
    }

    /** 기대값이 없거나 비어 있으면 항상 false */
    public static boolean matches(String expected, String actual) {
        if (expected == null || expected.isBlank() || actual == null) return false;
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
