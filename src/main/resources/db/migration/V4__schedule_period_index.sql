-- 달력 기간 조회 / 홈 "오늘 일정" 조회용 (사용자별 시작일 범위)
create index idx_schedule_user_start on schedule (user_id, start_date);
