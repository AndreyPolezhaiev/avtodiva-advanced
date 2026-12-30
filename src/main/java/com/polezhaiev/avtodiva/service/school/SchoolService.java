package com.polezhaiev.avtodiva.service.school;

import com.polezhaiev.avtodiva.dto.school.RegisterSchoolRequestDto;
import com.polezhaiev.avtodiva.dto.school.RegisterSchoolResponseDto;
import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.model.School;
import com.polezhaiev.avtodiva.model.SchoolStatus;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import com.polezhaiev.avtodiva.repository.SchoolRepository;
import com.polezhaiev.avtodiva.service.user.UserService;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class SchoolService {
    private final SchoolRepository schoolRepository;
    private final UserService userService;

    /** Creates the school together with its first administrator: either both or none. */
    public RegisterSchoolResponseDto register(RegisterSchoolRequestDto requestDto) {
        if (schoolRepository.existsBySlug(requestDto.getSlug())) {
            throw slugIsTaken(requestDto.getSlug());
        }

        School school = new School();
        school.setName(requestDto.getSchoolName());
        school.setSlug(requestDto.getSlug());
        school.setStatus(SchoolStatus.PENDING);
        try {
            schoolRepository.saveAndFlush(school);
        } catch (DataIntegrityViolationException e) {
            // a concurrent request has taken the slug after the check above
            throw slugIsTaken(requestDto.getSlug());
        }

        userService.createUser(school, requestDto.getEmail(), requestDto.getPassword(), Set.of(RoleName.ROLE_ADMIN));

        return new RegisterSchoolResponseDto(
                "School '" + school.getName() + "' has been created and is awaiting activation");
    }

    private static ConflictException slugIsTaken(String slug) {
        return new ConflictException("School with this slug already exists: " + slug);
    }
}
