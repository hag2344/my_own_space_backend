-- =====================================================================
-- Flyway callback: 마이그레이션이 끝날 때마다 실행 (반복 실행해도 무해)
--
-- Flyway 기록 테이블(flyway_schema_history)도 public 스키마에 생기므로
-- Supabase Data API 로 노출되지 않게 RLS 를 켠다.
-- (마이그레이션 파일 안에서 이 테이블을 바꾸면 Flyway 자신의 잠금과 교착되므로 여기서 처리)
-- =====================================================================
alter table if exists flyway_schema_history enable row level security;
