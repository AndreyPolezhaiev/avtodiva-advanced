package com.polezhaiev.avtodiva.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.polezhaiev.avtodiva.dto.weekend.ConflictingLessonDto;
import java.time.Instant;
import java.util.List;

public record ErrorResponseDto(
        int status,
        String error,
        String message,
        Instant timestamp,
        String path,
        // present only when a weekend overlaps booked lessons
        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<ConflictingLessonDto> conflictingLessons
) {
    public ErrorResponseDto(int status, String error, String message, Instant timestamp, String path) {
        this(status, error, message, timestamp, path, null);
    }
}
