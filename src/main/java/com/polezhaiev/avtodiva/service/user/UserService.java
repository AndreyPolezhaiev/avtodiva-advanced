package com.polezhaiev.avtodiva.service.user;

import com.polezhaiev.avtodiva.dto.user.ChangePasswordRequestDto;
import com.polezhaiev.avtodiva.dto.user.CreateUserRequestDto;
import com.polezhaiev.avtodiva.dto.user.ResetPasswordRequestDto;
import com.polezhaiev.avtodiva.exception.BadRequestException;
import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.exception.EntityNotFoundException;
import com.polezhaiev.avtodiva.dto.user.UpdateUserRolesRequestDto;
import com.polezhaiev.avtodiva.dto.user.UserResponseDto;
import com.polezhaiev.avtodiva.mapper.UserMapper;
import com.polezhaiev.avtodiva.model.School;
import com.polezhaiev.avtodiva.model.auth.Role;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import com.polezhaiev.avtodiva.model.auth.User;
import com.polezhaiev.avtodiva.repository.SchoolRepository;
import com.polezhaiev.avtodiva.repository.auth.RoleRepository;
import com.polezhaiev.avtodiva.repository.auth.UserRepository;
import com.polezhaiev.avtodiva.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class UserService {
    /** Roles an administrator can assign to employees. ROLE_INSTRUCTOR will be added later. */
    private static final Set<RoleName> ASSIGNABLE_ROLES = Set.of(RoleName.ROLE_ADMIN);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final SchoolRepository schoolRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;

    /** Creates an employee of the current school. */
    public UserResponseDto create(CreateUserRequestDto requestDto) {
        checkAssignable(requestDto.getRoles());

        School school = schoolRepository.getReferenceById(TenantContext.getRequiredSchoolId());
        User user = createUser(school, requestDto.getEmail(), requestDto.getPassword(), requestDto.getRoles());
        return userMapper.toResponseDto(user);
    }

    /** Doesn't check that the caller may do it: for registration of schools, where there is no current user. */
    public User createUser(School school, String email, String password, Set<RoleName> roleNames) {
        if (userRepository.findByEmail(email).isPresent()) {
            throw emailIsTaken(email);
        }

        User user = new User();
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(password));
        user.setRoles(findRoles(roleNames));
        user.setSchool(school);
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // a concurrent request has taken the email after the check above
            throw emailIsTaken(email);
        }
    }

    public void updateUserRoles(Long userId, UpdateUserRolesRequestDto requestDto) {
        Long schoolId = lockCurrentSchool();
        User user = userRepository.findByIdAndSchoolId(userId, schoolId)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + userId));

        checkAssignable(requestDto.roleNames());
        if (!requestDto.roleNames().contains(RoleName.ROLE_ADMIN) && isLastAdmin(user, schoolId)) {
            throw new ConflictException("Can't revoke ROLE_ADMIN from the last administrator of the school");
        }

        user.setRoles(findRoles(requestDto.roleNames()));

        userRepository.save(user);
    }

    public void changePassword(Long userId, ChangePasswordRequestDto requestDto) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + userId));

        if (!passwordEncoder.matches(requestDto.getCurrentPassword(), user.getPassword())) {
            throw new BadRequestException("Current password is incorrect");
        }

        setNewPassword(user, requestDto.getNewPassword());
    }

    /** For an administrator, when an employee of the school has lost the password. */
    public void resetPassword(Long userId, Long currentUserId, ResetPasswordRequestDto requestDto) {
        User user = userRepository.findByIdAndSchoolId(userId, TenantContext.getRequiredSchoolId())
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + userId));

        // otherwise a stolen token would be enough to take over the account
        if (userId.equals(currentUserId)) {
            throw new BadRequestException("Use PUT /api/users/me/password to change your own password");
        }

        setNewPassword(user, requestDto.getNewPassword());
    }

    /** Also invalidates all tokens issued to the user before. */
    private void setNewPassword(User user, String newPassword) {
        user.setPassword(passwordEncoder.encode(newPassword));
        // the DB rounds to microseconds, possibly up to the next second; truncated value is never in the future
        user.setPasswordChangedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));

        userRepository.save(user);
    }

    public List<UserResponseDto> findAll() {
        return userRepository.findAllBySchoolId(TenantContext.getRequiredSchoolId())
                .stream()
                .map(userMapper::toResponseDto)
                .toList();
    }

    public void deleteById(Long id, Long currentUserId) {
        Long schoolId = lockCurrentSchool();
        User user = userRepository.findByIdAndSchoolId(id, schoolId).orElseThrow(
                () -> new EntityNotFoundException("There is no registered user by id: " + id)
        );

        if (id.equals(currentUserId)) {
            throw new ConflictException("You can't delete yourself");
        }
        // possible only if the current user has just lost ROLE_ADMIN in a concurrent request
        if (isLastAdmin(user, schoolId)) {
            throw new ConflictException("Can't delete the last administrator of the school");
        }

        userRepository.delete(user);
    }

    /**
     * Must precede {@link #isLastAdmin}: otherwise two administrators removing each other at the same time would both
     * pass the check and leave the school without administrators.
     */
    private Long lockCurrentSchool() {
        Long schoolId = TenantContext.getRequiredSchoolId();
        schoolRepository.findByIdForUpdate(schoolId)
                .orElseThrow(() -> new EntityNotFoundException("School not found with id: " + schoolId));
        return schoolId;
    }

    private boolean isLastAdmin(User user, Long schoolId) {
        return user.getRoles().stream().anyMatch(role -> role.getName() == RoleName.ROLE_ADMIN)
                && userRepository.countBySchoolIdAndRolesName(schoolId, RoleName.ROLE_ADMIN) <= 1;
    }

    private static void checkAssignable(Set<RoleName> roleNames) {
        for (RoleName roleName : roleNames) {
            if (roleName == null || !ASSIGNABLE_ROLES.contains(roleName)) {
                throw new BadRequestException("Role can't be assigned: " + roleName);
            }
        }
    }

    private Set<Role> findRoles(Set<RoleName> roleNames) {
        return roleNames.stream()
                .map(roleName -> roleRepository.findByName(roleName)
                        .orElseThrow(() -> new EntityNotFoundException("Role not found: " + roleName)))
                .collect(Collectors.toSet());
    }

    private static ConflictException emailIsTaken(String email) {
        return new ConflictException("User with this email already exists: " + email);
    }
}
