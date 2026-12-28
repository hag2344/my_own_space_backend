package com.nhs.myownspace.auth.service;

import com.nhs.myownspace.bookreport.entity.BookReport;
import com.nhs.myownspace.diary.entity.Diary;
import com.nhs.myownspace.mymemory.entity.MyMemory;
import com.nhs.myownspace.schedule.dto.ScheduleMapper;
import com.nhs.myownspace.schedule.dto.ScheduleRequestDto;
import com.nhs.myownspace.user.entity.User;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 새 테스트 계정에 넣는 예시 글. 날짜는 만든 날을 기준으로 해서 언제 들어와도 최근 기록처럼 보인다.
 * 오늘의 일기는 비워 둔다 (둘러보는 사람이 직접 써 볼 수 있게).
 */
@Component
@RequiredArgsConstructor
class DemoSampleData {

    private final EntityManager em;
    private final Clock clock;

    void addTo(User user) {
        LocalDate today = LocalDate.now(clock);

        diary(user, today.minusDays(1), 1, "퇴근길에 만난 노을",
                "버스에서 내렸는데 하늘이 온통 주황색이었다.\n한 정거장을 일부러 걸었다. 사진보다 눈으로 본 게 더 예뻤다.",
                "회의 자료 마무리", "길 묻는 분께 끝까지 안내해 드린 것", "점심을 너무 급하게 먹었다", "일찍 일어나서 산책하기");
        diary(user, today.minusDays(3), 4, "비 오는 날의 김치전",
                "비가 와서 약속이 미뤄졌다. 대신 집에서 김치전을 부쳤다.\n첫 장은 태웠고 두 번째 장은 성공했다.",
                "밀린 빨래", "옆집에 전을 나눠 드린 것", "약속이 미뤄졌다고 짜증 낸 것", "우산 고치기");
        diary(user, today.minusDays(6), 5, "올해 첫눈",
                "창밖이 유난히 조용해서 보니 눈이 오고 있었다.\n장갑도 없이 나가서 작은 눈사람을 만들었다.",
                "책 반납", "고양이 밥 챙겨 준 것", "늦잠", "장갑 사기");

        memory(user, "강릉 당일치기", "/samples/sea.svg",
                "<h2>바다는 겨울에</h2><p>첫차를 타고 갔다. 바람이 세서 <strong>10분</strong>도 못 서 있었지만, 그래서 더 기억에 남는다.</p>"
                        + "<ul><li>순두부 아이스크림은 생각보다 짭짤했다</li><li>돌아오는 기차에서 모두 잠들었다</li></ul>");
        memory(user, "고양이가 처음 온 날", "/samples/cat.svg",
                "<p>소파 밑에서 세 시간을 안 나오다가, 불을 끄니 슬그머니 나와 발치에 앉았다.</p>"
                        + "<blockquote><p>이름은 그날 밤에 정했다. 단추.</p></blockquote>");

        book(user, "어린 왕자", "생텍쥐페리", "/samples/book-little-prince.svg", "친구가 다시 읽어 보라고 해서",
                "사막에 불시착한 조종사가 작은 별에서 온 아이를 만난다.",
                "어릴 때는 왕자가 안쓰러웠는데, 지금은 조종사 쪽에 마음이 갔다. 바쁘다는 말로 미뤄 둔 것들이 생각났다.");
        book(user, "데미안", "헤르만 헤세", "/samples/book-demian.svg", "제목은 많이 들었는데 읽은 적이 없어서",
                "싱클레어가 데미안을 만나 자기만의 길을 찾아간다.",
                "정답을 알려 주는 사람보다 질문을 던져 주는 사람이 오래 남는다는 것을 느꼈다.");

        schedule(user, "오전 산책", today, null, "#4CD137", "공원");
        schedule(user, "저녁 약속", today.plusDays(2), LocalTime.of(19, 0), "#FF7F50", "망원동");
        schedule(user, "치과 예약", today.plusDays(5), LocalTime.of(10, 30), "#3788d8", null);
    }

    private void diary(User user, LocalDate date, int weather, String title, String content,
                       String important, String kind, String reflection, String tomorrow) {
        em.persist(Diary.builder().user(user).todayDate(date).weatherId(weather).title(title).content(content)
                .wakeUpTime(LocalTime.of(7, 30)).sleepTime(LocalTime.of(23, 40))
                .todayImportantWork(important).todayKindWork(kind)
                .todaySelfReflection(reflection).tomorrowWork(tomorrow).build());
    }

    /** image: 사이트에 있는 예시 그림 (SampleImages) */
    private void memory(User user, String title, String image, String html) {
        em.persist(MyMemory.builder().user(user).title(title)
                .contentHtml("<p><img src=\"" + image + "\" alt=\"" + title + "\"></p>" + html)
                .imagePathsJson("[\"" + image + "\"]").build());
    }

    private void book(User user, String name, String author, String image, String motive, String plot, String realization) {
        em.persist(BookReport.builder().user(user).bookName(name).author(author).imagePath(image)
                .motive(motive).plot(plot).realization(realization).build());
    }

    /** time 이 없으면 하루종일. 시작·종료 규칙이 달력과 같도록 화면에서 저장할 때와 같은 변환을 쓴다 */
    private void schedule(User user, String title, LocalDate date, LocalTime time, String color, String location) {
        ScheduleRequestDto req = new ScheduleRequestDto();
        req.setTitle(title);
        req.setAllDay(time == null);
        req.setStartDate(time == null ? date.toString() : date.atTime(time).toString());
        req.setEndDate(time == null ? date.toString() : date.atTime(time.plusHours(1)).toString());
        req.setColor(color);
        req.setLocation(location);
        em.persist(ScheduleMapper.createEntity(req, user.getId()));
    }
}
