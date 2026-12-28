package com.nhs.myownspace.global.exception;

/** 지금은 처리할 여유가 없음 → 503. 잠시 뒤 다시 시도하면 되는 경우 */
public class ServiceBusyException extends RuntimeException {
    public ServiceBusyException(String message) {
        super(message);
    }
}
