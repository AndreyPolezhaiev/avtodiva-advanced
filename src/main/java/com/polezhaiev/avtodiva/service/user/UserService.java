package com.polezhaiev.avtodiva.service.user;

import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.exception.EntityNotFoundException;
import com.polezhaiev.avtodiva.dto.user.UpdateUserRolesRequestDto;
import com.polezhaiev.avtodiva.dto.user.UserRegistrationRequestDto;
import com.polezhaiev.avtodiva.dto.user.UserResponseDto;
import com.polezhaiev.avtodiva.mapper.UserMapper;
import com.polezhaiev.avtodiva.model.auth.Role;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import com.polezhaiev.avtodiva.model.auth.User;
import com.polezhaiev.avtodiva.repository.SchoolRepository;
import com.polezhaiev.avtodiva.repository.auth.RoleRepository;
import com.polezhaiev.avtodiva.repository.auth.UserRepository;
import com.polezhaiev.avtodiva.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class UserService {
    private static final Long DEFAULT_SCHOOL_ID = 1L;

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final SchoolRepository schoolRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;

    public void register(UserRegistrationRequestDto requestDto) {
        if (userRepository.findByEmail(requestDto.getEmail()).isPresent()) {
            throw new ConflictException("User with this email already exists: " + requestDto.getEmail());
        }

        User user = userMapper.toModel(requestDto);

        String hashedPassword = passwordEncoder.encode(requestDto.getPassword());
        user.setPassword(hashedPassword);

        Role defaultRole = roleRepository.findByName(RoleName.ROLE_USER)
                .orElseThrow(() -> new RuntimeException("Default role ROLE_USER not found in the database. " +
                        "Please check if database migrations were executed."));

        user.setRoles(Set.of(defaultRole));

        // TODO: replace with the onboarding of schools at multi-tenancy stage 4
        user.setSchool(schoolRepository.getReferenceById(DEFAULT_SCHOOL_ID));

        userRepository.save(user);
    }

    public void updateUserRoles(Long userId, UpdateUserRolesRequestDto requestDto) {
        User user = userRepository.findByIdAndSchoolId(userId, TenantContext.getRequiredSchoolId())
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + userId));

        Set<Role> newRoles = requestDto.roleNames().stream()
                .map(roleName -> roleRepository.findByName(roleName)
                        .orElseThrow(() -> new EntityNotFoundException("Role not found: " + roleName)))
                .collect(Collectors.toSet());

        user.setRoles(newRoles);

        userRepository.save(user);
    }

    public List<UserResponseDto> findAll() {
        return userRepository.findAllBySchoolId(TenantContext.getRequiredSchoolId())
                .stream()
                .map(userMapper::toResponseDto)
                .toList();
    }

    public void deleteById(Long id) {
        User user = userRepository.findByIdAndSchoolId(id, TenantContext.getRequiredSchoolId()).orElseThrow(
                () -> new EntityNotFoundException("There is no registered user by id: " + id)
        );

        userRepository.delete(user);
    }
}