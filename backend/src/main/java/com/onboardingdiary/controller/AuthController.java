package com.onboardingdiary.controller;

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
