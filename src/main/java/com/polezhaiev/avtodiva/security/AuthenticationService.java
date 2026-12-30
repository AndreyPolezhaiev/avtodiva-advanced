package com.polezhaiev.avtodiva.security;

import com.polezhaiev.avtodiva.dto.user.UserLoginRequestDto;
import com.polezhaiev.avtodiva.dto.user.UserLoginResponseDto;
import com.polezhaiev.avtodiva.exception.SchoolNotActiveException;
import com.polezhaiev.avtodiva.model.SchoolStatus;
import com.polezhaiev.avtodiva.model.auth.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthenticationService {
    private final JwtUtil jwtUtil;
    private final AuthenticationManager authenticationManager;

    public UserLoginResponseDto authenticate(UserLoginRequestDto requestDto) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        requestDto.getEmail(),
                        requestDto.getPassword()
                )
        );

        // after the password check, so that the status is not revealed to strangers
        SchoolStatus status = ((CustomUserDetails) authentication.getPrincipal()).getUser().getSchool().getStatus();
        if (status != SchoolStatus.ACTIVE) {
            throw new SchoolNotActiveException(status);
        }

        String token = jwtUtil.generateToken(authentication);
        return new UserLoginResponseDto(token);
    }
}