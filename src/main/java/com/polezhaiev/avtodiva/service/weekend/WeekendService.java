package com.polezhaiev.avtodiva.service.weekend;

import com.polezhaiev.avtodiva.exception.BadRequestException;
import com.polezhaiev.avtodiva.exception.EntityNotFoundException;
import com.polezhaiev.avtodiva.exception.WeekendConflictException;
import com.polezhaiev.avtodiva.dto.weekend.ConflictingLessonDto;
import com.polezhaiev.avtodiva.dto.weekend.CreateWeekendRequestDto;
import com.polezhaiev.avtodiva.dto.weekend.UpdateWeekendRequestDto;
import com.polezhaiev.avtodiva.dto.weekend.WeekendResponseDto;
import com.polezhaiev.avtodiva.dto.weekend.WeekendSearchParametersDto;
import com.polezhaiev.avtodiva.mapper.WeekendMapper;
import com.polezhaiev.avtodiva.model.Instructor;
import com.polezhaiev.avtodiva.model.ScheduleSlot;
import com.polezhaiev.avtodiva.model.Weekend;
import com.polezhaiev.avtodiva.repository.InstructorRepository;
import com.polezhaiev.avtodiva.repository.ScheduleSlotRepository;
import com.polezhaiev.avtodiva.repository.WeekendRepository;
import com.polezhaiev.avtodiva.repository.spec.impl.WeekendSpecificationBuilder;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Stream;

@Service
@Transactional
@RequiredArgsConstructor
public class WeekendService {
    private final WeekendRepository weekendRepository;
    private final InstructorRepository instructorRepository;
    private final ScheduleSlotRepository scheduleSlotRepository;
    private final WeekendMapper weekendMapper;
    private final WeekendSpecificationBuilder specificationBuilder;

    public List<WeekendResponseDto> saveAll(List<CreateWeekendRequestDto> requestDto) {
        if (requestDto.isEmpty()) {
            throw new BadRequestException("At least one weekend is required");
        }

        List<Weekend> weekends = requestDto.stream()
                .map(dto -> {
                    Instructor instructor = instructorRepository.findById(dto.getInstructorId()).orElseThrow(
                            () -> new EntityNotFoundException("Can't find instructor by id: " + dto.getInstructorId())
                    );
                    Weekend weekend = weekendMapper.toModel(dto);
                    weekend.setInstructor(instructor);
                    return weekend;
                })
                .toList();

        checkNoBookedLessons(weekends.stream()
                .flatMap(weekend -> findBookedLessons(
                        weekend.getInstructor().getId(),
                        weekend.getDate(),
                        weekend.getStartTime(),
                        weekend.getEndTime()))
                .distinct() // intervals of one request may overlap the same lesson
                .toList());

        List<Weekend> saved = weekendRepository.saveAll(weekends);

        return weekendMapper.toResponseDtoList(saved);
    }

    public List<WeekendResponseDto> searchWeekends(WeekendSearchParametersDto searchParameters) {
        Specification<Weekend> weekendSpecification = specificationBuilder.build(searchParameters);

        return weekendRepository.findAll(weekendSpecification)
                .stream()
                .map(weekendMapper::toResponseDto)
                .toList();
    }

    public WeekendResponseDto findById(Long id) {
        Weekend weekendFromRepo = weekendRepository.findByIdWithInstructor(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find weekend by id: " + id)
        );

        return weekendMapper.toResponseDto(weekendFromRepo);
    }

    public void deleteById(Long id) {
        Weekend weekendFromRepo = weekendRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find weekend by id: " + id)
        );

        weekendRepository.delete(weekendFromRepo);
    }

    public WeekendResponseDto updateById(Long id, UpdateWeekendRequestDto requestDto) {
        Weekend weekendFromRepo = weekendRepository.findByIdWithInstructor(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find weekend by id: " + id)
        );

        Instructor instructor = instructorRepository.findById(requestDto.getInstructorId()).orElseThrow(
                () -> new EntityNotFoundException("Can't find instructor by id: " + requestDto.getInstructorId())
        );

        checkNoBookedLessons(findBookedLessons(
                instructor.getId(), requestDto.getDate(), requestDto.getStartTime(), requestDto.getEndTime())
                .toList());

        weekendFromRepo.setDate(requestDto.getDate());
        weekendFromRepo.setStartTime(requestDto.getStartTime());
        weekendFromRepo.setEndTime(requestDto.getEndTime());
        weekendFromRepo.setInstructor(instructor);

        Weekend saved = weekendRepository.save(weekendFromRepo);

        return weekendMapper.toResponseDto(saved);
    }

    private void checkNoBookedLessons(List<ConflictingLessonDto> bookedLessons) {
        if (!bookedLessons.isEmpty()) {
            throw new WeekendConflictException(bookedLessons);
        }
    }

    private Stream<ConflictingLessonDto> findBookedLessons(Long instructorId, LocalDate date,
                                                           LocalTime startTime, LocalTime endTime) {
        return scheduleSlotRepository.findBookedInstructorSlots(instructorId, date, startTime, endTime)
                .stream()
                .map(this::toConflictingLesson);
    }

    private ConflictingLessonDto toConflictingLesson(ScheduleSlot slot) {
        return new ConflictingLessonDto(
                slot.getId(),
                slot.getDate(),
                slot.getStartTime(),
                slot.getEndTime(),
                slot.getInstructor().getName(),
                slot.getStudent() != null ? slot.getStudent().getName() : null,
                slot.getCar() != null ? slot.getCar().getName() : null
        );
    }
}
