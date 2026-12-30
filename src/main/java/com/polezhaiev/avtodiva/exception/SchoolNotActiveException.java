package com.polezhaiev.avtodiva.exception;

import com.polezhaiev.avtodiva.model.SchoolStatus;
import org.springframework.security.access.AccessDeniedException;

/**
 * Thrown at login when the school of the user is not active. Mapped to HTTP 403 as any AccessDeniedException.
 */
public class SchoolNotActiveException extends AccessDeniedException {
    public SchoolNotActiveException(SchoolStatus status) {
        super(messageFor(status));
    }

    public static String messageFor(SchoolStatus status) {
        return switch (status) {
            case PENDING -> "The school is awaiting activation";
            case BLOCKED -> "The school is blocked";
            case ACTIVE -> throw new IllegalArgumentException("The school is active");
        };
    }
}
