package com.retryengine.demo.exception;

import lombok.Getter;

@Getter
public class RetryableException extends RuntimeException {
    private final Integer httpStatus;
    public RetryableException(String message, int status) {
        super(message);
        this.httpStatus = status;
    }
}
