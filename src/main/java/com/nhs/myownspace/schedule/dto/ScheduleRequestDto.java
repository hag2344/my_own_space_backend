package com.nhs.myownspace.schedule.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class ScheduleRequestDto {

    @NotBlank(message = "제목을 입력해 주세요.")
    @Size(max = 100, message = "제목은 100자 이하로 입력해 주세요.")
    private String title;

    // "2025-11-16T12:00" 또는 "2025-11-16"
    @NotBlank(message = "시작일을 입력해 주세요.")
    private String startDate;

    // "2025-11-16T13:00" 또는 "2025-11-16"
    @NotBlank(message = "종료일을 입력해 주세요.")
    private String endDate;

    private boolean allDay;

    @Size(max = 100, message = "장소는 100자 이하로 입력해 주세요.")
    private String location;

    @Size(max = 20, message = "색상 값이 올바르지 않습니다.")
    private String color;

    private String description;
}
