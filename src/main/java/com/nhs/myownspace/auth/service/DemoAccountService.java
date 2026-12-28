package com.nhs.myownspace.auth.service;

import com.nhs.myownspace.global.exception.ServiceBusyException;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.repository.UserRepository;
import com.nhs.myownspace.user.service.AccountDeleter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * 테스트 계정: 가입 없이 둘러보는 24시간짜리 계정.
 * - 사람마다 따로 만들어서 다른 사람이 쓴 글이 보이지 않는다
 * - 같은 브라우저는 쿠키에 남긴 임의의 값(key)으로 쓰던 계정을 이어 쓴다
 * - 누구나 만들 수 있으므로 동시에 있는 개수를 제한한다. 글 개수와 길이, 사진 제한은 MemberGuard
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoAccountService {

    private static final String NICKNAME = "테스트 계정";
    private static final Duration LIFETIME = Duration.ofHours(24);
    /** 가득 찼을 때도 이만큼은 비우지 않는다 (쓰고 있는 사람을 쫓아내지 않도록) */
    private static final Duration PROTECTED = Duration.ofHours(1);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final AccountDeleter accountDeleter;
    private final RefreshTokenService refreshTokenService;
    private final DemoSampleData sampleData;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Value("${demo.max-accounts:50}")
    private int maxAccounts;

    public record DemoLogin(RefreshTokenService.TokenPair tokens, String key, Duration remaining) {}

    /** key 로 쓰던 계정을 찾으면 이어서, 없거나 기간이 지났으면 새 계정으로 로그인 */
    public DemoLogin login(String key) {
        deleteExpired();
        return resume(key).orElseGet(() -> {
            makeRoom();
            return create();
        });
    }

    /** 기간이 지난 테스트 계정과 그 데이터를 지운다. 지운 개수를 돌려준다 */
    public int deleteExpired() {
        List<Long> expired = userRepository.findDemoIdsExpiringBefore(clock.instant());
        expired.forEach(accountDeleter::delete);
        if (!expired.isEmpty()) log.info("기간이 지난 테스트 계정 삭제: {}개", expired.size());
        return expired.size();
    }

    private Optional<DemoLogin> resume(String key) {
        if (key == null || key.isBlank()) return Optional.empty();
        return tx.execute(status -> userRepository.findByDemoKeyHash(hash(key))
                .filter(u -> !u.isExpiredDemo(clock.instant()))
                .map(u -> loginAs(u, key)));
    }

    private void makeRoom() {
        if (userRepository.countByDemoExpiresAtIsNotNull() < maxAccounts) return;

        Instant evictable = clock.instant().plus(LIFETIME).minus(PROTECTED);
        Long oldest = userRepository.findDemoIdsExpiringBefore(evictable).stream().findFirst()
                .orElseThrow(() -> new ServiceBusyException("지금 테스트 계정을 쓰는 사람이 많습니다. 잠시 뒤에 다시 시도해 주세요."));
        accountDeleter.delete(oldest);
    }

    private DemoLogin create() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        return tx.execute(status -> {
            User user = userRepository.save(User.builder()
                    .nickname(NICKNAME)
                    .demoKeyHash(hash(key))
                    .demoExpiresAt(clock.instant().plus(LIFETIME))
                    .build());
            sampleData.addTo(user);
            log.info("테스트 계정 생성 - userId: {}", user.getId());
            return loginAs(user, key);
        });
    }

    private DemoLogin loginAs(User user, String key) {
        Duration remaining = Duration.between(clock.instant(), user.getDemoExpiresAt());
        return new DemoLogin(refreshTokenService.issue(user.getId()), key, remaining);
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
