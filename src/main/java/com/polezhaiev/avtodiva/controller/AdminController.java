package com.polezhaiev.avtodiva.controller;

import com.polezhaiev.avtodiva.dto.user.ResetPasswordRequestDto;
import com.polezhaiev.avtodiva.dto.user.UpdateUserRolesRequestDto;
import com.polezhaiev.avtodiva.model.auth.CustomUserDetails;
import com.polezhaiev.avtodiva.service.user.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/users")
public class AdminController {
    private final UserService userService;

    @PutMapping("/{id}/roles")
    @PreAuthorize("hasRole('ADMIN')")
    public void updateUserRoles(
            @PathVariable("id") Long userId,
            @RequestBody @Valid UpdateUserRolesRequestDto requestDto
    ) {
        userService.updateUserRoles(userId, requestDto);
    }

    @PutMapping("/{id}/password")
    @PreAuthorize("hasRole('ADMIN')")
    public void resetPassword(
            @PathVariable("id") Long userId,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestBody @Valid ResetPasswordRequestDto requestDto
    ) {
        userService.resetPassword(userId, currentUser.getUser().getId(), requestDto);
    }
}