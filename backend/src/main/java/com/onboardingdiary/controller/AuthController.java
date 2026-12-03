package com.onboardingdiary.controller;

import com.onboardingdiary.dto.AuthOptionsResponse;
import com.onboardingdiary.dto.LoginPasswordChangeRequest;
import com.onboardingdiary.dto.MessageResponse;
import com.onboardingdiary.dto.PasswordResetConfirmRequest;
import com.onboardingdiary.dto.PasswordResetLookupResponse;
import com.onboardingdiary.dto.PasswordResetRequest;
import com.onboardingdiary.service.PasswordResetService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import com.onboardingdiary.dto.AuthResponse;
import com.onboardingdiary.dto.ChallengeCodeRequest;
import com.onboardingdiary.dto.ChallengeRequest;
import com.onboardingdiary.dto.LoginVerifyRequest;
import com.onboardingdiary.dto.TotpSetupResponse;
import com.onboardingdiary.dto.LoginRequest;
import com.onboardingdiary.dto.SignupRequest;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Sign up, sign in, and session sign out")
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;

    static final String RESET_REQUESTED_MESSAGE = "If an account exists for this email, we've sent a password reset "
            + "link. Contact an administrator for help if you don't receive it.";

    @PostMapping("/signup")
    @Operation(summary = "Register a new PENDING user account")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(authService.signup(request));
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with email and password to receive a JWT")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return noStore(authService.login(request));
    }

    @PostMapping("/login/verify")
    @Operation(summary = "Second sign-in step: TOTP or recovery code for a TOTP_REQUIRED challenge")
    public ResponseEntity<AuthResponse> verifyLogin(@Valid @RequestBody LoginVerifyRequest request) {
        return noStore(authService.verifyLogin(request));
    }

    @PostMapping("/login/enrollment/start")
    @Operation(summary = "Forced enrollment: get a new authenticator secret for an ENROLLMENT_REQUIRED challenge")
    public ResponseEntity<TotpSetupResponse> startForcedEnrollment(@Valid @RequestBody ChallengeRequest request) {
        return noStore(authService.startForcedEnrollment(request));
    }

    @PostMapping("/login/enrollment/confirm")
    @Operation(summary = "Forced enrollment: confirm the first code, receive recovery codes and a session")
    public ResponseEntity<AuthResponse> confirmForcedEnrollment(@Valid @RequestBody ChallengeCodeRequest request) {
        return noStore(authService.confirmForcedEnrollment(request));
    }

    @PostMapping("/login/password-change")
    @Operation(summary = "Forced password change for a PASSWORD_CHANGE_REQUIRED challenge (temporary password)")
    public ResponseEntity<AuthResponse> completePasswordChange(@Valid @RequestBody LoginPasswordChangeRequest request) {
        return noStore(authService.completePasswordChange(request));
    }

    @GetMapping("/options")
    @Operation(summary = "Public sign-in options (whether password reset by email is available)")
    public AuthOptionsResponse options() {
        return new AuthOptionsResponse(passwordResetService.isAvailable());
    }

    @PostMapping("/password-reset/request")
    @Operation(summary = "Request a password reset link; the response never reveals whether the email exists")
    public ResponseEntity<MessageResponse> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        passwordResetService.request(request.email());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(new MessageResponse(RESET_REQUESTED_MESSAGE));
    }

    @GetMapping("/password-reset/{token}")
    @Operation(summary = "Check a password reset link without using it")
    public ResponseEntity<PasswordResetLookupResponse> lookupPasswordReset(@PathVariable String token) {
        return noStore(passwordResetService.lookup(token));
    }

    @PostMapping("/password-reset/confirm")
    @Operation(summary = "Set a new password from a reset link (TOTP or recovery code when enrolled)")
    public ResponseEntity<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        passwordResetService.confirm(request);
        return ResponseEntity.noContent().build();
    }

    static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @PostMapping("/logout")
    @Operation(summary = "Sign out and revoke active sessions by advancing tokens_valid_after")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        authService.logout(currentUser.id());
        return ResponseEntity.noContent().build();
    }
}
