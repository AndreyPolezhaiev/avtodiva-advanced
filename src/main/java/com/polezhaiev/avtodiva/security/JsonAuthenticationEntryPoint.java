package com.polezhaiev.avtodiva.security;

import com.polezhaiev.avtodiva.exception.ErrorResponseDto;
import com.polezhaiev.avtodiva.exception.SchoolNotActiveException;
import com.polezhaiev.avtodiva.model.SchoolStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Answers 401 with the common error body when a protected endpoint is called without valid authentication
 * (no token, malformed, wrongly signed or expired JWT), or 403 if the JWT is valid, but the school of the user
 * is not active.
 */
@Component
@RequiredArgsConstructor
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {
    /** Request attribute set by {@link JwtAuthenticationFilter}. */
    static final String INACTIVE_SCHOOL_STATUS = JsonAuthenticationEntryPoint.class.getName() + ".SCHOOL_STATUS";

    private final ObjectMapper objectMapper;

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        SchoolStatus schoolStatus = (SchoolStatus) request.getAttribute(INACTIVE_SCHOOL_STATUS);
        HttpStatus status = schoolStatus == null ? HttpStatus.UNAUTHORIZED : HttpStatus.FORBIDDEN;
        ErrorResponseDto body = new ErrorResponseDto(
                status.value(),
                status.getReasonPhrase(),
                schoolStatus == null
                        ? "Authentication is required to access this resource"
                        : SchoolNotActiveException.messageFor(schoolStatus),
                Instant.now(),
                request.getRequestURI()
        );
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
