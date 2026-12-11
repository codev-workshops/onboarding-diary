package com.codev.diary.auth;

import com.codev.diary.common.ConflictException;
import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.common.UnauthorizedException;
import com.codev.diary.security.AuthProperties;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.JwtTokenService;
import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import com.codev.diary.users.UserProfileDto;
import com.codev.diary.users.UserProfileMapper;
import com.codev.diary.users.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AuthService {

    static final String INVALID_CREDENTIALS = "Invalid email or password.";
    static final String INVALID_REFRESH = "Refresh token is invalid or has expired.";
    static final String INVALID_RESET = "Reset token is invalid or has expired.";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final UserProfileMapper profileMapper;
    private final ResetTokenSender resetTokenSender;
    private final AuthProperties properties;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordResetTokenRepository resetTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            UserProfileMapper profileMapper,
            ResetTokenSender resetTokenSender,
            AuthProperties properties) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.profileMapper = profileMapper;
        this.resetTokenSender = resetTokenSender;
        this.properties = properties;
    }

    public AuthResponse login(LoginRequest request) {
        User user = userRepository
                .findByEmailIgnoreCase(request.email().trim())
                .filter(User::isActive)
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS));
        return issueTokens(user);
    }

    public AuthResponse signup(SignupRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email().trim())) {
            throw new ConflictException("An account with this email already exists.");
        }
        PasswordPolicy.requireEncodable("password", request.password());
        User user = new User(
                request.email(), passwordEncoder.encode(request.password()), request.fullName().trim(), Role.RECRUIT);
        user.setMustChangePassword(false);
        return issueTokens(userRepository.save(user));
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refresh(RefreshRequest request) {
        Instant now = Instant.now();
        RefreshToken token = refreshTokenRepository
                .findByTokenHash(TokenHashing.sha256(request.refreshToken()))
                .orElseThrow(() -> new UnauthorizedException(INVALID_REFRESH));
        if (token.isExpired(now)) {
            throw new UnauthorizedException(INVALID_REFRESH);
        }
        User user = userRepository
                .findById(token.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> new UnauthorizedException(INVALID_REFRESH));
        if (token.getRevokedAt() != null || refreshTokenRepository.revokeIfActive(token.getId(), now) == 0) {
            // A rotated token is being replayed (or used twice at once): assume theft and end every session.
            refreshTokenRepository.revokeAllForUser(token.getUserId(), now);
            throw new UnauthorizedException(INVALID_REFRESH);
        }
        return issueTokens(user);
    }

    public void logout(AuthenticatedUser caller, LogoutRequest request) {
        if (request == null || request.refreshToken() == null || request.refreshToken().isBlank()) {
            return;
        }
        refreshTokenRepository
                .findByTokenHash(TokenHashing.sha256(request.refreshToken()))
                .filter(token -> token.getUserId().equals(caller.id()))
                .ifPresent(token -> token.revoke(Instant.now()));
    }

    @Transactional(readOnly = true)
    public UserProfileDto me(AuthenticatedUser caller) {
        return profileMapper.toDto(load(caller));
    }

    public UserProfileDto updateMe(AuthenticatedUser caller, UpdateProfileRequest request) {
        User user = load(caller);
        user.setFullName(request.fullName().trim());
        return profileMapper.toDto(user);
    }

    public void changePassword(AuthenticatedUser caller, ChangePasswordRequest request) {
        User user = load(caller);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw InvalidRequestException.forField("currentPassword", "Current password is incorrect.");
        }
        PasswordPolicy.requireEncodable("newPassword", request.newPassword());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
    }

    public void forgotPassword(ForgotPasswordRequest request) {
        Optional<User> found = userRepository.findByEmailIgnoreCase(request.email().trim()).filter(User::isActive);
        if (found.isEmpty()) {
            return;
        }
        User user = found.get();
        Instant now = Instant.now();
        resetTokenRepository.invalidateUnusedForUser(user.getId(), now);
        String raw = TokenHashing.newToken();
        Instant expiresAt = now.plus(Duration.ofMinutes(properties.resetTokenTtlMinutes()));
        resetTokenRepository.save(new PasswordResetToken(user.getId(), TokenHashing.sha256(raw), expiresAt));
        resetTokenSender.send(user, properties.resetLinkBaseUrl() + "?token=" + raw, expiresAt);
    }

    public void resetPassword(ResetPasswordRequest request) {
        PasswordPolicy.requireEncodable("newPassword", request.newPassword());
        Instant now = Instant.now();
        PasswordResetToken token = resetTokenRepository
                .findByTokenHash(TokenHashing.sha256(request.token()))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> InvalidRequestException.forField("token", INVALID_RESET));
        User user = userRepository
                .findById(token.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> InvalidRequestException.forField("token", INVALID_RESET));
        if (resetTokenRepository.markUsedIfUsable(token.getId(), now) == 0) {
            throw InvalidRequestException.forField("token", INVALID_RESET);
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        refreshTokenRepository.revokeAllForUser(user.getId(), now);
    }

    private User load(AuthenticatedUser caller) {
        return userRepository.findById(caller.id()).orElseThrow(() -> ResourceNotFoundException.of("User", caller.id()));
    }

    private AuthResponse issueTokens(User user) {
        String rawRefresh = TokenHashing.newToken();
        Instant expiresAt = Instant.now().plus(Duration.ofDays(properties.refreshTokenTtlDays()));
        refreshTokenRepository.save(new RefreshToken(user.getId(), TokenHashing.sha256(rawRefresh), expiresAt));
        return new AuthResponse(
                jwtTokenService.issueAccessToken(user),
                rawRefresh,
                AuthResponse.BEARER,
                jwtTokenService.ttlSeconds(),
                profileMapper.toDto(user));
    }
}
