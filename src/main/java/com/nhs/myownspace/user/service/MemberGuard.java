package com.nhs.myownspace.user.service;

import com.nhs.myownspace.global.exception.UnauthorizedException;
import com.nhs.myownspace.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원의 데이터를 저장하기 전에 그 회원이 있는지 확인한다 (DB 에 외래 키가 없으므로 코드가 확인).
 * 탈퇴해도 이미 발급된 access 토큰은 만료될 때까지 유효해서, 확인하지 않으면 주인 없는 데이터가 생긴다.
 */
@Component
@RequiredArgsConstructor
public class MemberGuard {

    private final UserRepository userRepository;

    /**
     * 없는 회원이면 401. 있으면 트랜잭션이 끝날 때까지 탈퇴가 시작되지 못하게 회원 행을 공유 잠금한다.
     * 탈퇴가 먼저 시작됐으면 끝날 때까지 기다렸다가 401 이 된다. 같은 회원의 저장끼리는 서로 기다리지 않는다.
     * 탈퇴(AccountDeleter)와 잠그는 순서가 같도록 트랜잭션에서 가장 먼저 부른다 (교착 방지).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireMember(Long userId) {
        if (userRepository.findAndShareLockById(userId).isEmpty()) {
            throw new UnauthorizedException("사용자 정보를 찾을 수 없습니다. 다시 로그인해 주세요.");
        }
    }
}
