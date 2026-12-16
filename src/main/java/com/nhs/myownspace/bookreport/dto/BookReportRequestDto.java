package com.nhs.myownspace.bookreport.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BookReportRequestDto {

    @NotBlank(message = "도서명을 입력해 주세요.")
    @Size(max = 100, message = "도서명은 100자 이하로 입력해 주세요.")
    private String bookName;

    @Size(max = 100, message = "출판사는 100자 이하로 입력해 주세요.")
    private String publisher;

    @Size(max = 100, message = "저자는 100자 이하로 입력해 주세요.")
    private String author;

    private String motive;
    private String plot;

    @NotBlank(message = "느낀 점을 입력해 주세요.")
    private String realization;

    // 표지 이미지 path (없으면 null 또는 빈 문자열)
    private String imagePath;
}
