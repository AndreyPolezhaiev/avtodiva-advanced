package com.polezhaiev.avtodiva.dto.weekend;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A booked lesson that prevents a weekend from being saved
 */
public record ConflictingLessonDto(
        Long slotId,
        LocalDate date,
        LocalTime startTime,
        LocalTime endTime,
        String instructorName,
        String studentName,
        String carName
) {
}
