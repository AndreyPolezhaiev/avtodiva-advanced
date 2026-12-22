package com.polezhaiev.avtodiva.service.schedule.util;

import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.dto.schedule.CreateScheduleSlotRequestDto;
import com.polezhaiev.avtodiva.dto.schedule.UpdateScheduleSlotRequestDto;
import com.polezhaiev.avtodiva.model.ScheduleSlot;
import com.polezhaiev.avtodiva.repository.ScheduleSlotRepository;
import com.polezhaiev.avtodiva.repository.WeekendRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;

@Service
@RequiredArgsConstructor
public class ScheduleValidatorService {
    private final WeekendRepository weekendRepository;
    private final ScheduleSlotRepository scheduleSlotRepository;

    public void checkScheduleConflicts(CreateScheduleSlotRequestDto requestDto) {
        if (weekendRepository.existsWeekendConflict(
                requestDto.getInstructorId(),
                requestDto.getDate(),
                requestDto.getStartTime(),
                requestDto.getEndTime()
        )) {
            throw new ConflictException("The slot falls during off/non-working hours!");
        }

        if (scheduleSlotRepository.existsBookedInstructorAndCarConflict(
                requestDto.getInstructorId(),
                requestDto.getCarId(),
                requestDto.getDate(),
                requestDto.getStartTime(),
                requestDto.getEndTime()
        )) {
            throw new ConflictException("That car or instructor is already busy at this time!");
        }

        checkStudentConflict(
                requestDto.getStudentId(),
                requestDto.getDate(),
                requestDto.getStartTime(),
                requestDto.getEndTime(),
                null
        );
    }

    public void checkScheduleConflictsExcluding(UpdateScheduleSlotRequestDto requestDto, Long excludedSlotId) {
        if (weekendRepository.existsWeekendConflict(
                requestDto.getInstructorId(),
                requestDto.getDate(),
                requestDto.getStartTime(),
                requestDto.getEndTime()
        )) {
            throw new ConflictException("The slot falls during off/non-working hours!");
        }

        if (scheduleSlotRepository.existsBookedInstructorAndCarConflictExcluding(
                requestDto.getInstructorId(),
                requestDto.getCarId(),
                requestDto.getDate(),
                requestDto.getStartTime(),
                requestDto.getEndTime(),
                excludedSlotId // exclude the slot itself, otherwise it will always cause a conflict
        )) {
            throw new ConflictException("This instructor or car is already busy at this time!");
        }

        checkStudentConflict(
                requestDto.getStudentId(),
                requestDto.getDate(),
                requestDto.getStartTime(),
                requestDto.getEndTime(),
                excludedSlotId
        );
    }

    private void checkStudentConflict(Long studentId, LocalDate date, LocalTime startTime, LocalTime endTime,
                                      Long excludedSlotId) {
        // a free slot has no student
        if (studentId == null) {
            return;
        }

        if (scheduleSlotRepository.existsBookedStudentConflict(studentId, date, startTime, endTime, excludedSlotId)) {
            throw new ConflictException("This student already has a lesson at this time!");
        }
    }

    /**
     * Checks if the key fields have changed
     *
     * @param existing
     * @param requestDto
     * @return
     */
    public boolean areKeyFieldsChanged(ScheduleSlot existing, UpdateScheduleSlotRequestDto requestDto) {
        return !existing.getInstructor().getId().equals(requestDto.getInstructorId()) ||
                !existing.getCar().getId().equals(requestDto.getCarId()) ||
                !existing.getDate().equals(requestDto.getDate()) ||
                !existing.getStartTime().equals(requestDto.getStartTime()) ||
                !existing.getEndTime().equals(requestDto.getEndTime());
    }

    /**
     * Checks if the request books the slot for a student other than the current one (or if there was no student before).
     * Removing the student is not a change that needs a conflict check.
     */
    public boolean isStudentChanged(ScheduleSlot existing, UpdateScheduleSlotRequestDto requestDto) {
        if (requestDto.getStudentId() == null) {
            return false;
        }
        return existing.getStudent() == null
                || !existing.getStudent().getId().equals(requestDto.getStudentId());
    }
}
