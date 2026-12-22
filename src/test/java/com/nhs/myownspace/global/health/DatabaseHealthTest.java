package com.nhs.myownspace.global.health;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** 공개 주소에서 부르므로, 아무리 자주 불려도 DB 와 서버 스레드에 부담을 주지 않아야 한다 */
class DatabaseHealthTest {

    private final DataSource dataSource = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final AtomicLong now = new AtomicLong();
    private final DatabaseHealth health = new DatabaseHealth(dataSource, now::get);

    @BeforeEach
    void healthyDatabase() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(anyInt())).thenReturn(true);
    }

    private void pass(long seconds) {
        now.addAndGet(TimeUnit.SECONDS.toNanos(seconds));
    }

    @Test
    void 자주_불러도_5초에_한_번만_DB를_확인하고_연결을_돌려준다() throws Exception {
        for (int i = 0; i < 5; i++) assertThat(health.isUp()).isTrue();
        verify(dataSource, times(1)).getConnection();
        verify(connection, times(1)).close();

        pass(6);
        assertThat(health.isUp()).isTrue();
        verify(dataSource, times(2)).getConnection();
    }

    @Test
    void DB가_끊기면_비정상_돌아오면_정상() throws Exception {
        assertThat(health.isUp()).isTrue();

        when(dataSource.getConnection()).thenThrow(new SQLException("secret-host"));
        pass(6);
        assertThat(health.isUp()).isFalse();

        doReturn(connection).when(dataSource).getConnection();
        pass(6);
        assertThat(health.isUp()).isTrue();
    }

    @Test
    @Timeout(10)
    void 확인이_오래_걸리는_동안_다른_요청은_기다리지_않고_직전_결과를_받는다() throws Exception {
        assertThat(health.isUp()).isTrue();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(dataSource.getConnection()).thenAnswer(call -> {
            started.countDown();
            release.await();
            return connection;
        });
        pass(6);
        CompletableFuture<Boolean> slow = CompletableFuture.supplyAsync(health::isUp);
        started.await();

        assertThat(health.isUp()).isTrue();

        release.countDown();
        assertThat(slow.get()).isTrue();
        verify(dataSource, times(2)).getConnection();
    }
}
