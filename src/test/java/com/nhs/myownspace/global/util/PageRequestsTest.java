package com.nhs.myownspace.global.util;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

class PageRequestsTest {

    @Test
    void 음수_page는_0으로_size는_1에서_50사이로_보정한다() {
        assertThat(PageRequests.of(-3, 10, Sort.unsorted()).getPageNumber()).isZero();
        assertThat(PageRequests.of(0, 100_000, Sort.unsorted()).getPageSize()).isEqualTo(PageRequests.MAX_SIZE);
        assertThat(PageRequests.of(0, 0, Sort.unsorted()).getPageSize()).isEqualTo(1);
        assertThat(PageRequests.of(2, 20, Sort.unsorted()).getPageSize()).isEqualTo(20);
    }
}
