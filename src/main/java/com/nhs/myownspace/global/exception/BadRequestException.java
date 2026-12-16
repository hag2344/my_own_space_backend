package com.nhs.myownspace.global.exception;

/**
 * 클라이언트 요청이 잘못된 경우 (400)
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
