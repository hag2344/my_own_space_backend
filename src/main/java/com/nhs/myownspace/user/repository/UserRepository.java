package com.nhs.myownspace.user.repository;

import com.nhs.myownspace.user.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findById(Long userId);

    /** 공유 잠금(for share). 트랜잭션이 끝날 때까지 다른 트랜잭션이 이 회원을 지울 수 없다 (MemberGuard) */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select u from User u where u.id = :id")
    Optional<User> findAndShareLockById(@Param("id") Long id);
}