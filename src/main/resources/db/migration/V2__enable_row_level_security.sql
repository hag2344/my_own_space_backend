-- =====================================================================
-- V2: Row Level Security(RLS) 켜기
--
-- Supabase 는 public 스키마 테이블을 Data API(PostgREST)로 외부에 노출할 수 있다.
-- RLS 를 켜고 정책(policy)을 만들지 않으면 anon/authenticated 역할로는 어떤 행도 볼 수 없다.
-- 백엔드는 postgres 역할(BYPASSRLS)로 접속하므로 앱 동작에는 영향이 없다.
--
-- - 앱 테이블 7개: 운영에서는 2026-12 보안 조치 때 이미 켜 두었음 (다시 켜도 무해)
-- - flyway_schema_history 는 여기서 건드리면 Flyway 잠금과 교착되므로 callback/afterMigrate.sql 에서 처리
-- =====================================================================

alter table user_info             enable row level security;
alter table user_oauth            enable row level security;
alter table schedule              enable row level security;
alter table diary                 enable row level security;
alter table my_memory             enable row level security;
alter table book_report           enable row level security;
alter table uploaded_file         enable row level security;
