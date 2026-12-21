package com.polezhaiev.avtodiva.service.schedule.util;

import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.dto.schedule.CreateScheduleSlotRequestDto;
import com.polezhaiev.avtodiva.dto.schedule.UpdateScheduleSlotRequestDto;
import com.polezhaiev.avtodiva.model.ScheduleSlot;
import com.polezhaiev.avtodiva.repository.ScheduleSlotRepository;
import com.polezhaiev.avtodiva.repository.WeekendRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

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
}
