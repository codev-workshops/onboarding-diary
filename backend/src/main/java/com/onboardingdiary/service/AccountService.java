package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.dto.AuthResponse;
import com.onboardingdiary.dto.ChangePasswordRequest;
import com.onboardingdiary.dto.UpdateProfileRequest;
import com.onboardingdiary.dto.UserProfileResponse;
import com.onboardingdiary.dto.VerificationRequest;
import com.onboardingdiary.exception.CommittingApiException;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.mapper.UserMapper;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final UserRepository userRepository;
    private final BusinessTime businessTime;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final TwoFactorService twoFactorService;

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        User user = userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        return userMapper.toProfileResponse(user);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        if (!request.getVersion().equals(user.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This record was updated elsewhere. Reload the latest version before saving."
            );
        }

        user.setName(request.getName().trim());
        if (request.isStartDateSpecified()) {
            user.setStartDate(request.getStartDate());
        }
        User saved = userRepository.saveAndFlush(user);
        return userMapper.toProfileResponse(saved);
    }

    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public AuthResponse changePassword(UUID userId, ChangePasswordRequest request) {
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("PASSWORD_TOO_LONG", "New password must not exceed 72 bytes.");
        }
        User user = userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
        }
        if (twoFactorService.isActive(user)) {
            twoFactorService.requireStepUp(user, new VerificationRequest(request.code(), request.recoveryCode()));
        }

        Instant newCutoff = businessTime.now().plusMillis(1);
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setTokensValidAfter(newCutoff);
        user.setPasswordChangedAt(businessTime.now());
        user.setMustChangePassword(false);
        user.setTempPasswordExpiresAt(null);

        User saved = userRepository.saveAndFlush(user);
        String freshToken = jwtService.generateToken(saved, newCutoff);
        return new AuthResponse(freshToken, userMapper.toProfileResponse(saved));
    }

    @Transactional(rollbackFor = Exception.class)
    public void revokeSessions(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        user.setTokensValidAfter(businessTime.now().plusMillis(1));
        userRepository.saveAndFlush(user);
    }
}
