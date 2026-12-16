package com.nhs.myownspace.global.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 외부 서비스(Supabase Storage, Kakao 등) 호출 실패.
 * - 응답 지연(타임아웃): 504 Gateway Timeout
 * - 그 외 실패: 502 Bad Gateway
 */
@Getter
public class ExternalServiceException extends RuntimeException {

    private final HttpStatus status;

    private ExternalServiceException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public static ExternalServiceException timeout(String message, Throwable cause) {
        return new ExternalServiceException(HttpStatus.GATEWAY_TIMEOUT, message, cause);
    }

    public static ExternalServiceException failed(String message, Throwable cause) {
        return new ExternalServiceException(HttpStatus.BAD_GATEWAY, message, cause);
    }
}
