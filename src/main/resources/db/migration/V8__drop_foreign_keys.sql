-- =====================================================================
-- V8: 외래 키 제거. 앞으로 데이터 정합성은 코드가 지킨다
--
-- - 저장할 때 회원이 있는지 확인하고 탈퇴와 겹치지 않게 잠금: MemberGuard
-- - 탈퇴할 때 딸린 데이터 삭제: AccountDeleter
-- - 그래도 남은 주인 없는 데이터 정리: OrphanCleaner (정리 cron 에서 실행)
--
-- 칼럼과 색인(user_id 등)은 그대로 두므로 조회 방식과 속도는 바뀌지 않는다.
-- 이름이 자동으로 붙은 외래 키도 빠뜨리지 않도록 이 스키마의 외래 키를 모두 찾아 지운다.
-- 이전 버전 서버가 아직 요청을 받는 중에 실행되므로, 잠금을 오래 기다리지 않고 실패시킨다.
-- =====================================================================
set local lock_timeout = '10s';

do $$
declare
    fk record;
begin
    for fk in
        select conrelid::regclass as tbl, conname
        from pg_constraint
        where contype = 'f' and connamespace = current_schema()::regnamespace
    loop
        execute format('alter table %s drop constraint %I', fk.tbl, fk.conname);
    end loop;
end $$;
