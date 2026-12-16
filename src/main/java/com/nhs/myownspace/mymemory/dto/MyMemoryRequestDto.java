package com.nhs.myownspace.mymemory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class MyMemoryRequestDto {

    @NotBlank(message = "제목을 입력해 주세요.")
    @Size(max = 100, message = "제목은 100자 이하로 입력해 주세요.")
    private String title;

    // Toast UI Editor 에서 넘어온 HTML
    @NotBlank(message = "내용을 입력해 주세요.")
    private String contentHtml;

    // 이 글에서 실제로 사용하는 이미지 path 들
    @NotNull(message = "이미지 목록 값이 필요합니다.")
    private List<String> imagePaths;
}
