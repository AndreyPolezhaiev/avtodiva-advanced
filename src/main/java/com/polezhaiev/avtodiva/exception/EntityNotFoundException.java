package com.polezhaiev.avtodiva.exception;

/**
 * Thrown when a requested entity does not exist. Mapped to HTTP 404.
 */
public class EntityNotFoundException extends RuntimeException {
    public EntityNotFoundException(String message) {
        super(message);
    }
}
