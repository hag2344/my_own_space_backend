package com.nhs.myownspace.user.service;

import com.nhs.myownspace.global.exception.UnauthorizedException;
import com.nhs.myownspace.user.dto.UserMapper;
import com.nhs.myownspace.user.dto.UserResponseDto;
import com.nhs.myownspace.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;

    /**
     * 로그인된 사용자 정보 조회.
     * 토큰은 유효하지만 사용자가 DB에 없으면(탈퇴 등) 다시 로그인하도록 401.
     */
    public UserResponseDto getMyInfo(Long userId) {
        return userRepository.findById(userId)
                .map(UserMapper::responseDto)
                .orElseThrow(() -> {
                    log.warn("DB에서 사용자 정보 없음 - userId: {}", userId);
                    return new UnauthorizedException("사용자 정보를 찾을 수 없습니다. 다시 로그인해 주세요.");
                });
    }
}
