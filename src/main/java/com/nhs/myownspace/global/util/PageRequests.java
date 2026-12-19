package com.nhs.myownspace.global.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * 목록 조회용 PageRequest 생성기.
 * - page 가 음수면 0 으로
 * - size 는 1 ~ MAX_SIZE 범위로 제한 (과도한 조회/외부 서명 호출 방지)
 */
public final class PageRequests {

    public static final int MAX_SIZE = 50;

    private PageRequests() {
    }

    public static PageRequest of(int page, int size, Sort sort) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);
        return PageRequest.of(safePage, safeSize, sort);
    }
}
