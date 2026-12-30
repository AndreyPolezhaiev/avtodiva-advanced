package com.polezhaiev.avtodiva.controller;

import com.polezhaiev.avtodiva.dto.user.ChangePasswordRequestDto;
import com.polezhaiev.avtodiva.dto.user.CreateUserRequestDto;
import com.polezhaiev.avtodiva.dto.user.UserResponseDto;
import com.polezhaiev.avtodiva.model.auth.CustomUserDetails;
import com.polezhaiev.avtodiva.service.user.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;

    @GetMapping("/all")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UserResponseDto>> getAllUsers() {
        List<UserResponseDto> allUsers = userService.findAll();

        return ResponseEntity.status(HttpStatus.OK).body(allUsers);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponseDto createUser(@RequestBody @Valid CreateUserRequestDto requestDto) {
        return userService.create(requestDto);
    }

    @PutMapping("/me/password")
    public void changePassword(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestBody @Valid ChangePasswordRequestDto requestDto
    ) {
        userService.changePassword(currentUser.getUser().getId(), requestDto);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUserById(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails currentUser) {
        userService.deleteById(id, currentUser.getUser().getId());
    }
}
