package com.codev.onboardingdiary.security;

import com.codev.onboardingdiary.common.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

/** Writes 401/403 responses from the security filter chain in the standard API error format. */
@Component
public class JsonSecurityHandlers {

    private final ObjectMapper mapper;

    public JsonSecurityHandlers(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public AuthenticationEntryPoint entryPoint() {
        return (req, res, ex) -> write(req, res, HttpStatus.UNAUTHORIZED, "Authentication required");
    }

    /** API calls get a JSON 403; page requests for another role's pages are sent to the caller's own home. */
    public AccessDeniedHandler accessDenied() {
        return (req, res, ex) -> {
            if (!(ex instanceof CsrfException) && "GET".equals(req.getMethod())
                    && !req.getRequestURI().startsWith(req.getContextPath() + "/api/")
                    && !req.getRequestURI().startsWith(req.getContextPath() + "/actuator/")) {
                res.sendRedirect(req.getContextPath() + "/");
                return;
            }
            write(req, res, HttpStatus.FORBIDDEN, ex instanceof CsrfException
                    ? "Missing or invalid CSRF token" : "You do not have permission to perform this action");
        };
    }

    public void write(HttpServletRequest req, HttpServletResponse res, HttpStatus status, String message)
            throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        mapper.writeValue(res.getOutputStream(),
                GlobalExceptionHandler.body(status, message, req, List.of()));
    }
}
