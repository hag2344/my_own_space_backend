package com.nhs.myownspace.user.service;

import com.nhs.myownspace.global.exception.BadRequestException;
import com.nhs.myownspace.global.exception.ServiceBusyException;
import com.nhs.myownspace.global.exception.UnauthorizedException;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * 회원의 데이터를 저장하기 전에 그 회원이 있는지 확인한다 (DB 에 외래 키가 없으므로 코드가 확인).
 * 탈퇴해도 이미 발급된 access 토큰은 만료될 때까지 유효해서, 확인하지 않으면 주인 없는 데이터가 생긴다.
 *
 * 테스트 계정은 가입 없이 누구나 만들 수 있어서 저장할 수 있는 양도 여기서 제한한다.
 * (제한에 걸리면 400. 프론트는 403 을 받으면 로그인을 갱신하려 하므로 쓰지 않는다)
 *
 * 401 로 거부할 때 되돌릴지는 부른 쪽의 트랜잭션이 정한다 (noRollbackFor).
 * RefreshTokenService 는 401 이어도 "토큰 폐기"를 커밋해야 하기 때문이다.
 */
@Component
@RequiredArgsConstructor
public class MemberGuard {

    private static final int DEMO_MAX_ITEMS = 20;
    private static final int DEMO_MAX_TEXT = 10_000;
    private static final int DEMO_MAX_PHOTOS = 3;
    private static final int DEMO_MAX_PHOTO_MB = 5;

    private final UserRepository userRepository;
    private final EntityManager em;
    private final Clock clock;

    /** 테스트 계정 전체가 함께 쓰는 사진 수. 5MB x 40장 = 200MB (무료 저장소 1GB) */
    @Value("${demo.max-photos:40}")
    private int demoMaxPhotosInTotal;

    /**
     * 없는 회원이거나 기간이 지난 테스트 계정이면 401. 있으면 트랜잭션이 끝날 때까지 탈퇴가 시작되지 못하게 회원 행을 공유 잠금한다.
     * 탈퇴가 먼저 시작됐으면 끝날 때까지 기다렸다가 401 이 된다. 같은 회원의 저장끼리는 서로 기다리지 않는다.
     * 탈퇴(AccountDeleter)와 잠그는 순서가 같도록 트랜잭션에서 가장 먼저 부른다 (교착 방지).
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = UnauthorizedException.class)
    public User requireMember(Long userId) {
        return userRepository.findAndShareLockById(userId)
                .filter(u -> !u.isExpiredDemo(clock.instant()))
                .orElseThrow(() -> new UnauthorizedException("사용자 정보를 찾을 수 없습니다. 다시 로그인해 주세요."));
    }

    /** 새 글을 저장하기 전. texts: 길이 제한이 없는 칸들 */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = UnauthorizedException.class)
    public void requireCanCreate(Long userId, Class<?> type, String... texts) {
        User user = requireMember(userId);
        if (!user.isDemo()) return;

        requireShortForDemo(texts);
        long count = em.createQuery("select count(e) from " + type.getSimpleName() + " e where e.user.id = :id", Long.class)
                .setParameter("id", userId).getSingleResult();
        if (count >= DEMO_MAX_ITEMS) {
            throw new BadRequestException("테스트 계정은 종류마다 " + DEMO_MAX_ITEMS + "개까지 쓸 수 있습니다.");
        }
    }

    /** 있는 글을 고치기 전 */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = UnauthorizedException.class)
    public void requireCanUpdate(Long userId, String... texts) {
        if (requireMember(userId).isDemo()) requireShortForDemo(texts);
    }

    /** 사진을 저장소에 올리기 전과 기록하기 전. bytes: 사진 크기 */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = UnauthorizedException.class)
    public User requireCanUpload(Long userId, long bytes) {
        User user = requireMember(userId);
        if (!user.isDemo()) return user;

        if (bytes > DEMO_MAX_PHOTO_MB * 1024L * 1024L) {
            throw new BadRequestException("테스트 계정은 한 장에 " + DEMO_MAX_PHOTO_MB + "MB까지 올릴 수 있습니다.");
        }
        long mine = em.createQuery("select count(f) from UploadedFile f where f.user.id = :id", Long.class)
                .setParameter("id", userId).getSingleResult();
        if (mine >= DEMO_MAX_PHOTOS) {
            throw new BadRequestException("테스트 계정은 사진을 " + DEMO_MAX_PHOTOS + "장까지 올릴 수 있습니다. (저장하지 않은 사진도 셉니다)");
        }
        long total = em.createQuery("select count(f) from UploadedFile f where f.user.demoExpiresAt is not null", Long.class)
                .getSingleResult();
        if (total >= demoMaxPhotosInTotal) {
            throw new ServiceBusyException("지금 테스트 계정으로 올린 사진이 많습니다. 잠시 뒤에 다시 시도해 주세요.");
        }
        return user;
    }

    private static void requireShortForDemo(String... texts) {
        int length = Stream.of(texts).filter(Objects::nonNull).mapToInt(String::length).sum();
        if (length > DEMO_MAX_TEXT) {
            throw new BadRequestException("테스트 계정은 글 하나에 " + String.format("%,d", DEMO_MAX_TEXT) + "자까지 쓸 수 있습니다.");
        }
    }
}
