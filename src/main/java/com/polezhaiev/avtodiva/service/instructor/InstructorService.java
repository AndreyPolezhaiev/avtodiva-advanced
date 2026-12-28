package com.polezhaiev.avtodiva.service.instructor;

import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.exception.EntityNotFoundException;
import com.polezhaiev.avtodiva.dto.instructor.CreateInstructorRequestDto;
import com.polezhaiev.avtodiva.dto.instructor.InstructorDetailedResponseDto;
import com.polezhaiev.avtodiva.dto.instructor.InstructorResponseDto;
import com.polezhaiev.avtodiva.mapper.InstructorMapper;
import com.polezhaiev.avtodiva.model.Instructor;
import com.polezhaiev.avtodiva.model.template.time.ScheduleTemplate;
import com.polezhaiev.avtodiva.repository.InstructorRepository;
import com.polezhaiev.avtodiva.service.schedule.ScheduleSlotService;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@Transactional
@RequiredArgsConstructor
public class InstructorService {
    private final InstructorRepository instructorRepository;
    private final InstructorMapper instructorMapper;
    private final ScheduleSlotService scheduleSlotService;

    public InstructorResponseDto save(CreateInstructorRequestDto requestDto) {
        if (instructorRepository.existsByNameIgnoreCase(requestDto.getName())) {
            throw new ConflictException("Instructor with name '" + requestDto.getName() + "' already exists!");
        }

        Instructor instructor = instructorMapper.toModel(requestDto);
        instructor.setSlots(new ArrayList<>());
        instructor.setWeekends(new ArrayList<>());

        ScheduleTemplate scheduleTemplate = new ScheduleTemplate();
        instructor.setScheduleTemplate(scheduleTemplate);

        Instructor savedInstructor = instructorRepository.save(instructor);

        return instructorMapper.toResponseDto(savedInstructor);
    }

    public List<InstructorResponseDto> findAll() {
        return instructorRepository.findAll()
                .stream()
                .map(instructorMapper::toResponseDto)
                .toList();
    }

    public InstructorResponseDto findById(Long id) {
        Instructor instructorFromRepo = instructorRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find instructor by id: " + id)
        );

        return instructorMapper.toResponseDto(instructorFromRepo);
    }

    public InstructorDetailedResponseDto findDetailedById(Long id) {
        Instructor instructorFromRepo = instructorRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find instructor by id: " + id)
        );

        return instructorMapper.toDetailedResponseDto(instructorFromRepo);
    }

    public void deleteById(Long id) {
        Instructor instructorFromRepo = instructorRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find instructor by id: " + id)
        );

        scheduleSlotService.deleteSlotsByInstructorId(id);

        instructorRepository.delete(instructorFromRepo);
    }

    public InstructorResponseDto updateById(Long id, CreateInstructorRequestDto requestDto) {
        Instructor instructorFromRepo = instructorRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find instructor by id: " + id)
        );

        // an unchanged name is not checked: duplicates created before this check must stay editable
        if (!instructorFromRepo.getName().equalsIgnoreCase(requestDto.getName())
                && instructorRepository.existsByNameIgnoreCaseAndIdNot(requestDto.getName(), id)) {
            throw new ConflictException("Instructor with name '" + requestDto.getName() + "' already exists!");
        }

        instructorFromRepo.setName(requestDto.getName());

        Instructor updatedInstructor = instructorRepository.save(instructorFromRepo);

        return instructorMapper.toResponseDto(updatedInstructor);
    }
}
