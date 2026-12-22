package com.nhs.myownspace.global.health;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

/**
 * DB 가 응답하는지 확인한다.
 * 누구나 부를 수 있는 주소에서 쓰므로 결과를 5초 동안 재사용하고, 한 번에 한 요청만 DB 를 확인한다.
 * (DB 가 멈췄을 때 상태 확인 요청들이 서버 스레드를 모두 붙잡지 않도록)
 */
@Slf4j
@Component
public class DatabaseHealth {

    private static final long REUSE_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final int VALIDATION_SECONDS = 2;

    private record Result(boolean up, long checkedAt) {}

    private final DataSource dataSource;
    private final LongSupplier clock;
    private final ReentrantLock checking = new ReentrantLock();
    private volatile Result last;

    @Autowired
    public DatabaseHealth(DataSource dataSource) {
        this(dataSource, System::nanoTime);
    }

    DatabaseHealth(DataSource dataSource, LongSupplier clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    public boolean isUp() {
        if (isFresh(last)) return last.up();
        if (!checking.tryLock()) {
            // 다른 요청이 확인하는 중이면 기다리지 않는다 (첫 확인 전이면 아직 정상이라고 할 수 없다)
            Result previous = last;
            return previous != null && previous.up();
        }
        try {
            if (!isFresh(last)) {
                boolean up = check();
                last = new Result(up, clock.getAsLong());
            }
            return last.up();
        } finally {
            checking.unlock();
        }
    }

    private boolean isFresh(Result result) {
        return result != null && clock.getAsLong() - result.checkedAt() < REUSE_NANOS;
    }

    private boolean check() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(VALIDATION_SECONDS);
        } catch (SQLException e) {
            log.warn("DB 상태 확인 실패: {}", e.getMessage());
            return false;
        }
    }
}
