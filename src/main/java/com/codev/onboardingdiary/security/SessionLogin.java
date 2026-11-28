package com.codev.onboardingdiary.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/** Stores an authenticated principal in the HTTP session (with session-fixation protection). */
@Component
public class SessionLogin {

    private final SecurityContextRepository repository;
    private final ChangeSessionIdAuthenticationStrategy fixation = new ChangeSessionIdAuthenticationStrategy();

    public SessionLogin(SecurityContextRepository repository) {
        this.repository = repository;
    }

    public void establish(Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        request.getSession(true);
        fixation.onAuthentication(auth, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        repository.saveContext(context, request, response);
    }
}
