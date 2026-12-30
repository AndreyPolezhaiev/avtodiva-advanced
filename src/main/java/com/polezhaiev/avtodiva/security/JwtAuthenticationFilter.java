package com.polezhaiev.avtodiva.security;

import com.polezhaiev.avtodiva.model.School;
import com.polezhaiev.avtodiva.model.SchoolStatus;
import com.polezhaiev.avtodiva.model.auth.CustomUserDetails;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;
    private final CustomUserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        
        String token = parseJwt(request);

        Optional<Long> userId = token != null && jwtUtil.isValidToken(token)
                ? jwtUtil.getUserId(token)
                : Optional.empty();

        if (userId.isPresent()) {
            try {
                CustomUserDetails userDetails = userDetailsService.loadUserById(userId.get());

                // from the DB, not from the token
                School school = userDetails.getUser().getSchool();

                if (isIssuedBeforePasswordChange(token, userDetails.getUser().getPasswordChangedAt())) {
                    // continue unauthenticated, so the entry point answers 401
                    SecurityContextHolder.clearContext();
                } else if (school.getStatus() == SchoolStatus.ACTIVE) {
                    Authentication authentication = new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            userDetails.getAuthorities()
                    );

                    SecurityContextHolder.getContext().setAuthentication(authentication);
                    TenantContext.setSchoolId(school.getId());
                } else {
                    // continue unauthenticated, so the entry point answers 403 on protected endpoints,
                    // while login with another account still works
                    request.setAttribute(JsonAuthenticationEntryPoint.INACTIVE_SCHOOL_STATUS, school.getStatus());
                }
            } catch (UsernameNotFoundException e) {
                // user was deleted after the token was issued: continue unauthenticated,
                // so the entry point answers 401
                SecurityContextHolder.clearContext();
            }
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            // the thread is reused by requests of other schools
            TenantContext.clear();
        }
    }

    /**
     * The time of issue is truncated to seconds in the token, so the time of the change has to be truncated too:
     * otherwise a token issued right after the change, within the same second, would be rejected.
     */
    private boolean isIssuedBeforePasswordChange(String token, Instant passwordChangedAt) {
        if (passwordChangedAt == null) {
            return false;
        }
        Instant changedAt = passwordChangedAt.truncatedTo(ChronoUnit.SECONDS);
        return jwtUtil.getIssuedAt(token).map(issuedAt -> issuedAt.isBefore(changedAt)).orElse(true);
    }

    private String parseJwt(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}