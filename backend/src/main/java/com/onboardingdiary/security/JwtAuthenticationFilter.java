package com.onboardingdiary.security;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.EmailVerification;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.EmailVerificationRepository;
import com.onboardingdiary.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final BusinessTime businessTime;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            JwtService.ParsedToken parsed = jwtService.parseToken(token);
            Optional<User> userOpt = userRepository.findWithRelationsById(parsed.userId());
            if (userOpt.isEmpty()) {
                markAuthError(request, "UNAUTHORIZED", "Invalid or expired session.");
                filterChain.doFilter(request, response);
                return;
            }

            User user = userOpt.get();
            if (user.getAccountStatus() != AccountStatus.ACTIVE) {
                markAuthError(request, "ACCOUNT_DISABLED", "Your account has been disabled. Please contact an administrator.");
                filterChain.doFilter(request, response);
                return;
            }

            long validAfterMs = user.getTokensValidAfter().toEpochMilli();
            if (parsed.issuedAtMs() < validAfterMs) {
                markAuthError(request, "TOKEN_REVOKED", "Your session has expired or been revoked. Please sign in again.");
                filterChain.doFilter(request, response);
                return;
            }

            if (user.getRole() == UserRole.EMAIL_VERIFICATION && verificationExpired(user)) {
                markAuthError(request, "UNAUTHORIZED", "Invalid or expired session.");
                filterChain.doFilter(request, response);
                return;
            }

            AuthenticatedUser principal = AuthenticatedUser.from(user);
            var authority = new SimpleGrantedAuthority("ROLE_" + user.getRole().name());
            var authentication = new UsernamePasswordAuthenticationToken(principal, null, List.of(authority));
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (JwtException ex) {
            markAuthError(request, "INVALID_TOKEN", "Invalid or expired authentication token.");
        }

        filterChain.doFilter(request, response);
    }

    /** Past the 24-hour deadline the account is treated as already purged (US-44). */
    private boolean verificationExpired(User user) {
        return emailVerificationRepository.findByUserId(user.getId())
                .map(EmailVerification::getExpiresAt)
                .map(expiresAt -> !expiresAt.isAfter(businessTime.now()))
                .orElse(true);
    }

    private void markAuthError(HttpServletRequest request, String code, String message) {
        request.setAttribute(RestAuthenticationEntryPoint.ATTR_ERROR_CODE, code);
        request.setAttribute(RestAuthenticationEntryPoint.ATTR_ERROR_MESSAGE, message);
    }
}
