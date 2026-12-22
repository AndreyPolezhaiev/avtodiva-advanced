package com.polezhaiev.avtodiva.exception;

import com.polezhaiev.avtodiva.dto.weekend.ConflictingLessonDto;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;
import lombok.Getter;

/**
 * Thrown when a weekend overlaps booked lessons of the instructor. Mapped to HTTP 409 with the list of these lessons.
 */
@Getter
public class WeekendConflictException extends ConflictException {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final transient List<ConflictingLessonDto> conflictingLessons;

    public WeekendConflictException(List<ConflictingLessonDto> conflictingLessons) {
        super(buildMessage(conflictingLessons));
        this.conflictingLessons = conflictingLessons;
    }

    private static String buildMessage(List<ConflictingLessonDto> lessons) {
        return lessons.stream()
                .map(lesson -> "%s %s–%s — Instructor: %s, Student: %s, Car: %s".formatted(
                        DATE_FORMAT.format(lesson.date()),
                        TIME_FORMAT.format(lesson.startTime()),
                        TIME_FORMAT.format(lesson.endTime()),
                        lesson.instructorName(),
                        lesson.studentName(),
                        lesson.carName()))
                .collect(Collectors.joining("; ", "There are booked lessons at this time: ", ""));
    }
}
