package com.nhs.myownspace.user.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주인(회원)이 없는 데이터를 치운다. 정상이라면 항상 0건이고, 있으면 저장이나 탈퇴 코드에 빠진 곳이 있다는 뜻이다.
 * 이미지 기록은 지우지 않고 "지울 대상"으로만 돌린다. 실제 파일까지 지우는 일은 이미지 정리 작업이 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrphanCleaner {

    private final EntityManager em;

    @Transactional
    public int clean() {
        int total = 0;
        for (Class<?> type : AccountDeleter.OWNED) {
            total += run(type.getSimpleName(), "delete from " + type.getSimpleName() + " e"
                    + " where not exists (select 1 from User u where u.id = e.user.id)");
        }
        total += run("UploadedFile", """
                update UploadedFile f
                set f.user = null, f.used = false, f.refType = null, f.refId = null, f.usedAt = null
                where f.user is not null and not exists (select 1 from User u where u.id = f.user.id)
                """);
        total += run("UploadedFileRef", """
                delete from UploadedFileRef r
                where not exists (select 1 from UploadedFile f where f.id = r.file.id and f.user is not null)
                """);
        return total;
    }

    private int run(String name, String jpql) {
        int count = em.createQuery(jpql).executeUpdate();
        if (count > 0) log.warn("[OrphanCleaner] 주인 없는 데이터 정리 - {}: {}건", name, count);
        return count;
    }
}
