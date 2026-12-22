package com.nhs.myownspace.auth.service;

import com.nhs.myownspace.global.exception.BadRequestException;
import com.nhs.myownspace.user.Provider;
import com.nhs.myownspace.user.repository.UserOauthRepository;
import com.nhs.myownspace.user.service.AccountDeleter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 회원 탈퇴. 순서가 중요하다.
 * 1) 방금 카카오에 로그인한 계정이 지금 회원과 같은지 확인
 * 2) 카카오 연결 끊기: 실패하면 중단 (아무것도 지우지 않음)
 * 3) 데이터 삭제: 실패하면 전부 되돌린다. 다시 로그인하면 같은 계정으로 이어지므로 재시도할 수 있다
 * 카카오 응답을 기다리는 동안 DB 연결을 붙잡지 않도록 3)만 트랜잭션으로 실행한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    private final KakaoService kakaoService;
    private final UserOauthRepository userOauthRepository;
    private final AccountDeleter accountDeleter;

    public void withdraw(Long userId, String code) {
        KakaoService.Session kakao = kakaoService.openSession(code);
        if (kakao == null) {
            throw new BadRequestException("카카오 계정을 확인하지 못했습니다. 다시 시도해 주세요.");
        }
        if (!userOauthRepository.existsByProviderAndProviderIdAndUser_Id(
                Provider.KAKAO, kakao.user().getProviderId(), userId)) {
            throw new BadRequestException("지금 로그인한 회원과 다른 카카오 계정입니다. 탈퇴하지 않았습니다.");
        }

        kakaoService.unlink(kakao.accessToken());
        accountDeleter.delete(userId);
        log.info("회원 탈퇴 완료 - userId: {}", userId);
    }
}
