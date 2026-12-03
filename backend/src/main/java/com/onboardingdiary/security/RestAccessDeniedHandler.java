package com.onboardingdiary.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.exception.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import com.onboardingdiary.domain.UserRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        boolean unverified = isUnverified(SecurityContextHolder.getContext().getAuthentication());
        ApiErrorResponse body = ApiErrorResponse.of(
                unverified ? "EMAIL_NOT_VERIFIED" : "FORBIDDEN",
                unverified
                        ? "Verify your email address to continue. Check your inbox for the verification link."
                        : "You do not have permission to perform this action.",
                List.of(),
                request.getRequestURI()
        );
        objectMapper.writeValue(response.getOutputStream(), body);
    }

    private static boolean isUnverified(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> ("ROLE_" + UserRole.EMAIL_VERIFICATION.name()).equals(a.getAuthority()));
    }
}
