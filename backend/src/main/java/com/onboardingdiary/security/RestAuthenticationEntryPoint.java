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
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    public static final String ATTR_ERROR_CODE = "auth_error_code";
    public static final String ATTR_ERROR_MESSAGE = "auth_error_message";

    private final ObjectMapper objectMapper;

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException {
        String code = (String) request.getAttribute(ATTR_ERROR_CODE);
        String message = (String) request.getAttribute(ATTR_ERROR_MESSAGE);
        if (code == null) {
            code = "UNAUTHORIZED";
        }
        if (message == null) {
            message = "Authentication is required to access this resource.";
        }

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse body = ApiErrorResponse.of(code, message, List.of(), request.getRequestURI());
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
