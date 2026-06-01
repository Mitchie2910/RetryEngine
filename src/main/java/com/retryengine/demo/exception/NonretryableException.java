package com.retryengine.demo.exception;

import lombok.Getter;

@Getter
public class NonretryableException extends RuntimeException {
    private final Integer httpStatus;
    public NonretryableException(String message, int status) {
        super(message);
        this.httpStatus = status;
    }

}
