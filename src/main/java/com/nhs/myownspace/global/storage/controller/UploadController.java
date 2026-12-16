package com.nhs.myownspace.global.storage.controller;

import com.nhs.myownspace.auth.dto.LoginUser;
import com.nhs.myownspace.global.dto.ApiResponse;
import com.nhs.myownspace.global.storage.dto.UploadResponseDto;
import com.nhs.myownspace.global.storage.model.UploadFolder;
import com.nhs.myownspace.global.storage.service.UploadManagerService;
import com.nhs.myownspace.global.storage.util.FileValidateUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@RestController
@RequestMapping("/api/uploads")
@RequiredArgsConstructor
public class UploadController {

    private final UploadManagerService uploadManagerService;

    /**
     * 이미지 임시 업로드 (글 저장 시 markUsed 로 사용 확정)
     * - 잘못된 파일: 400 (BadRequestException)
     * - 저장소 지연/실패: 504/502 (ExternalServiceException)
     */
    @PostMapping(value = "/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UploadResponseDto>> uploadImage(
            @AuthenticationPrincipal LoginUser user,
            @RequestParam("folder") UploadFolder folder,
            @RequestPart("file") MultipartFile file
    ) throws Exception {
        FileValidateUtil.validateImage(file);

        var result = uploadManagerService.uploadTemp(user.userId(), file, folder);

        log.info("[Upload] ok folder={}, size={}, path={}", folder, file.getSize(), result.path());

        return ResponseEntity.ok(ApiResponse.ok(
                UploadResponseDto.builder()
                        .path(result.path())
                        .url(result.url())
                        .build()
        ));
    }
}
