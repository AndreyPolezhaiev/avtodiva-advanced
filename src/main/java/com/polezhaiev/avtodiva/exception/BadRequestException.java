package com.polezhaiev.avtodiva.exception;

/**
 * Thrown when a request is valid syntactically but cannot be processed with the given input. Mapped to HTTP 400.
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
