package com.nhs.myownspace.user.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name="user_info")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor @Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 50)
    private String nickname;

    @Column(name = "profile_image", length = 300)
    private String profileImage;

    /** 테스트 계정만 값이 있다 (DemoAccountService) */
    @Column(name = "demo_key_hash", length = 64, unique = true)
    private String demoKeyHash;

    @Column(name = "demo_expires_at")
    private Instant demoExpiresAt;

    public boolean isDemo() {
        return demoExpiresAt != null;
    }

    public boolean isExpiredDemo(Instant now) {
        return isDemo() && !demoExpiresAt.isAfter(now);
    }


}
