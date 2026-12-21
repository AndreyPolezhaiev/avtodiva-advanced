package com.polezhaiev.avtodiva.exception;

/**
 * Thrown on duplicates and schedule conflicts. Mapped to HTTP 409.
 */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
