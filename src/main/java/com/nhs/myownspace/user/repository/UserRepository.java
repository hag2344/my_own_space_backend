package com.nhs.myownspace.user.repository;

import com.nhs.myownspace.user.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findById(Long userId);

    /** 공유 잠금(for share). 트랜잭션이 끝날 때까지 다른 트랜잭션이 이 회원을 지울 수 없다 (MemberGuard) */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select u from User u where u.id = :id")
    Optional<User> findAndShareLockById(@Param("id") Long id);

    // ===== 테스트 계정 =====

    Optional<User> findByDemoKeyHash(String demoKeyHash);

    long countByDemoExpiresAtIsNotNull();

    /** 먼저 만든 것부터 */
    @Query("select u.id from User u where u.demoExpiresAt <= :time order by u.demoExpiresAt, u.id")
    List<Long> findDemoIdsExpiringBefore(@Param("time") Instant time);
}