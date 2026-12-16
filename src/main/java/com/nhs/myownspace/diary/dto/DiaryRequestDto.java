package com.nhs.myownspace.diary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class DiaryRequestDto {

    @NotBlank(message = "제목을 입력해 주세요.")
    @Size(max = 100, message = "제목은 100자 이하로 입력해 주세요.")
    private String title;

    // "2025-12-06"
    @NotBlank(message = "날짜를 입력해 주세요.")
    private String todayDate;

    private int weatherId;
    private String wakeUpTime;
    private String sleepTime;

    @NotBlank(message = "내용을 입력해 주세요.")
    private String content;

    private String todayImportantWork;
    private String todayKindWork;
    private String todaySelfReflection;
    private String tomorrowWork;
}
