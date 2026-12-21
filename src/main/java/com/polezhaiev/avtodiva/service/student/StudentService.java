package com.polezhaiev.avtodiva.service.student;

import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.exception.EntityNotFoundException;
import com.polezhaiev.avtodiva.dto.student.CreateStudentRequestDto;
import com.polezhaiev.avtodiva.dto.student.StudentResponseDto;
import com.polezhaiev.avtodiva.dto.student.StudentSearchParametersDto;
import com.polezhaiev.avtodiva.dto.student.UpdateStudentRequestDto;
import com.polezhaiev.avtodiva.mapper.StudentMapper;
import com.polezhaiev.avtodiva.model.Student;
import com.polezhaiev.avtodiva.repository.StudentRepository;
import com.polezhaiev.avtodiva.repository.spec.impl.StudentSpecificationBuilder;
import com.polezhaiev.avtodiva.service.schedule.ScheduleSlotService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
@RequiredArgsConstructor
public class StudentService {
    private final ScheduleSlotService scheduleSlotService;
    private final StudentRepository studentRepository;
    private final StudentMapper studentMapper;
    private final StudentSpecificationBuilder specificationBuilder;

    public StudentResponseDto save(CreateStudentRequestDto requestDto) {
        String cleanPhone = requestDto.getPhoneNumber().replaceAll("\\D", "");
        requestDto.setPhoneNumber(cleanPhone);

        if (studentRepository.existsByPhoneNumber(
                requestDto.getPhoneNumber())
        ) {
            throw new ConflictException(
                    "Student with phone number '" + requestDto.getPhoneNumber() + "' already exists!"
            );
        }

        Student student = studentMapper.toModel(requestDto);
        student.setScheduleSlots(List.of());

        Student saved = studentRepository.save(student);
        
        return studentMapper.toResponseDto(saved);
    }

    public List<StudentResponseDto> findAll() {
        return studentRepository.findAll()
                .stream()
                .map(studentMapper::toResponseDto)
                .toList();
    }

    public List<StudentResponseDto> searchStudents(StudentSearchParametersDto searchParameters) {
        Specification<Student> studentSpecification = specificationBuilder.build(searchParameters);

        return studentRepository.findAll(studentSpecification)
                .stream()
                .map(studentMapper::toResponseDto)
                .toList();
    }

    public StudentResponseDto findById(Long id) {
        Student studentFromRepo = studentRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find student by id: " + id)
        );

        return studentMapper.toResponseDto(studentFromRepo);
    }

    public StudentResponseDto findByPhoneNumber(String phoneNumber) {
        return studentRepository.findByPhoneNumber(phoneNumber)
                .map(studentMapper::toResponseDto)
                .orElse(null);
    }

    public void deleteById(Long id) {
        Student studentFromRepo = studentRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find student by id: " + id)
        );

        scheduleSlotService.clearSlotsByStudentId(id);

        studentRepository.delete(studentFromRepo);
    }

    public StudentResponseDto updateById(Long id, UpdateStudentRequestDto requestDto) {
        Student studentFromRepo = studentRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find student by id: " + id)
        );

        String cleanPhone = requestDto.getPhoneNumber().replaceAll("\\D", "");
        requestDto.setPhoneNumber(cleanPhone);

        boolean isNameChanged = !studentFromRepo.getName().equalsIgnoreCase(requestDto.getName());
        boolean isPhoneChanged = (studentFromRepo.getPhoneNumber() == null && requestDto.getPhoneNumber() != null) ||
                (studentFromRepo.getPhoneNumber() != null && !studentFromRepo.getPhoneNumber().equals(requestDto.getPhoneNumber()));

        if (isNameChanged || isPhoneChanged) {
            if (studentRepository.existsByPhoneNumber(requestDto.getPhoneNumber())) {
                throw new ConflictException(
                        "Student with phone number: " + requestDto.getPhoneNumber() + " already exists!"
                );
            }
        }

        studentFromRepo.setName(requestDto.getName());
        studentFromRepo.setPhoneNumber(requestDto.getPhoneNumber());

        Student saved = studentRepository.save(studentFromRepo);
        return studentMapper.toResponseDto(saved);
    }
}
