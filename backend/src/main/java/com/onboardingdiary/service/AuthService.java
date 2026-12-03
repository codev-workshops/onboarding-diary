package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.AuthResponse;
import com.onboardingdiary.dto.LoginRequest;
import com.onboardingdiary.dto.SignupRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.exception.UnauthorizedException;
import com.onboardingdiary.mapper.UserMapper;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final BusinessTime businessTime;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UserMapper userMapper;

    @Transactional(rollbackFor = Exception.class)
    public AuthResponse signup(SignupRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("PASSWORD_TOO_LONG", "Password must not exceed 72 bytes.");
        }
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("EMAIL_ALREADY_REGISTERED", "An account with this email already exists.");
        }

        Instant now = businessTime.now();

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.PENDING);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setTokensValidAfter(now);

        User saved = userRepository.saveAndFlush(user);
        String token = jwtService.generateToken(saved, now);
        return new AuthResponse(token, userMapper.toProfileResponse(saved));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password."));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password.");
        }

        if (user.getAccountStatus() == AccountStatus.DISABLED) {
            throw new ForbiddenException(
                    "ACCOUNT_DISABLED",
                    "Your account has been disabled. Please contact an administrator."
            );
        }

        Instant now = businessTime.now();
        Instant validAfter = user.getTokensValidAfter().truncatedTo(ChronoUnit.MILLIS);
        Instant issuedAt = now.isBefore(validAfter) ? validAfter : now;

        String token = jwtService.generateToken(user, issuedAt);
        return new AuthResponse(token, userMapper.toProfileResponse(user));
    }

    @Transactional(rollbackFor = Exception.class)
    public void logout(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        user.setTokensValidAfter(businessTime.now().plusMillis(1));
        userRepository.saveAndFlush(user);
    }
}
