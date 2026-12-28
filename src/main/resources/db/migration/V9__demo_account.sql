-- =====================================================================
-- V9: 테스트 계정 (가입 없이 24시간 동안 둘러보는 계정)
--
-- 두 칼럼 모두 null 이면 일반 회원이다.
-- demo_key_hash: 같은 브라우저가 쓰던 계정을 이어 쓰기 위한 임의 값의 SHA-256 (원문은 브라우저 쿠키에만 있음)
-- =====================================================================
alter table user_info
    add column demo_key_hash   varchar(64),
    add column demo_expires_at timestamptz,
    add constraint uk_user_info_demo_key unique (demo_key_hash);

create index idx_user_info_demo_expires on user_info (demo_expires_at) where demo_expires_at is not null;
