package com.nhs.myownspace.user.service;

import com.nhs.myownspace.auth.entity.RefreshToken;
import com.nhs.myownspace.bookreport.entity.BookReport;
import com.nhs.myownspace.diary.entity.Diary;
import com.nhs.myownspace.global.storage.service.UploadManagerService;
import com.nhs.myownspace.mymemory.entity.MyMemory;
import com.nhs.myownspace.schedule.entity.Schedule;
import com.nhs.myownspace.user.entity.User;
import com.nhs.myownspace.user.entity.UserOauth;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 한 회원의 데이터를 한 트랜잭션으로 모두 지운다. 하나라도 실패하면 전부 되돌린다 */
@Service
@RequiredArgsConstructor
public class AccountDeleter {

    /** user 를 참조하는 엔티티. 새로 추가하면 여기에도 넣는다 (빠뜨리면 AccountDeletionIT 가 실패) */
    private static final List<Class<?>> OWNED = List.of(
            Schedule.class, Diary.class, MyMemory.class, BookReport.class, RefreshToken.class, UserOauth.class);

    private final EntityManager em;
    private final UploadManagerService uploadManagerService;

    @Transactional
    public void delete(Long userId) {
        // 다른 탭에서 저장 중인 글이 끼어들지 못하게 회원 행을 먼저 잠근다.
        // JPA 의 PESSIMISTIC_WRITE 는 PostgreSQL 에서 외래 키 검사를 막지 않아 직접 for update 를 쓴다
        em.createNativeQuery("select id from user_info where id = :id for update")
                .setParameter("id", userId)
                .getResultList();

        uploadManagerService.releaseAllOfUser(userId);
        OWNED.forEach(type -> deleteWhere(type, "user.id", userId));
        deleteWhere(User.class, "id", userId);
    }

    private void deleteWhere(Class<?> type, String field, Long userId) {
        em.createQuery("delete from " + type.getSimpleName() + " e where e." + field + " = :id")
                .setParameter("id", userId)
                .executeUpdate();
    }
}
