package com.polezhaiev.avtodiva.controller;

import com.polezhaiev.avtodiva.dto.school.RegisterSchoolRequestDto;
import com.polezhaiev.avtodiva.dto.school.RegisterSchoolResponseDto;
import com.polezhaiev.avtodiva.dto.user.UserLoginRequestDto;
import com.polezhaiev.avtodiva.dto.user.UserLoginResponseDto;
import com.polezhaiev.avtodiva.security.AuthenticationService;
import com.polezhaiev.avtodiva.service.school.SchoolService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth")
public class AuthController {
    private final SchoolService schoolService;
    private final AuthenticationService authenticationService;

    @PostMapping("/login")
    public UserLoginResponseDto login(@RequestBody @Valid UserLoginRequestDto requestDto) {
        return authenticationService.authenticate(requestDto);
    }

    @PostMapping("/register-school")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterSchoolResponseDto registerSchool(@RequestBody @Valid RegisterSchoolRequestDto requestDto) {
        return schoolService.register(requestDto);
    }
}
