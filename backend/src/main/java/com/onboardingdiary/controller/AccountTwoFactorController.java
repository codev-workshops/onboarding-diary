package com.onboardingdiary.controller;

import com.onboardingdiary.dto.AuthResponse;
import com.onboardingdiary.dto.CodeRequest;
import com.onboardingdiary.dto.RecoveryCodesResponse;
import com.onboardingdiary.dto.TotpSetupResponse;
import com.onboardingdiary.dto.VerificationRequest;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.TwoFactorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account/totp")
@RequiredArgsConstructor
@Tag(name = "Two-factor authentication", description = "Self-service TOTP enrollment, device change, recovery codes")
public class AccountTwoFactorController {

    private final TwoFactorService twoFactorService;

    @PostMapping("/enrollment/start")
    @Operation(summary = "Start enrollment: new secret valid for 10 minutes")
    public ResponseEntity<TotpSetupResponse> startEnrollment(@AuthenticationPrincipal AuthenticatedUser user) {
        return noStore(twoFactorService.startEnrollment(user.id()));
    }

    @PostMapping("/enrollment/confirm")
    @Operation(summary = "Confirm enrollment with a code; returns recovery codes and a fresh token")
    public ResponseEntity<AuthResponse> confirmEnrollment(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CodeRequest request) {
        return noStore(twoFactorService.confirmEnrollment(user.id(), request.code()));
    }

    @PostMapping("/device-change/start")
    @Operation(summary = "Start device change after verifying the current device or a recovery code")
    public ResponseEntity<TotpSetupResponse> startDeviceChange(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody VerificationRequest request) {
        return noStore(twoFactorService.startDeviceChange(user.id(), request));
    }

    @PostMapping("/device-change/confirm")
    @Operation(summary = "Confirm the new device with its code; returns a fresh token")
    public ResponseEntity<AuthResponse> confirmDeviceChange(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CodeRequest request) {
        return noStore(twoFactorService.confirmDeviceChange(user.id(), request.code()));
    }

    @PostMapping("/recovery-codes/regenerate")
    @Operation(summary = "Replace all recovery codes")
    public ResponseEntity<RecoveryCodesResponse> regenerate(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody VerificationRequest request) {
        return noStore(twoFactorService.regenerateRecoveryCodes(user.id(), request));
    }

    @PostMapping("/unenroll")
    @Operation(summary = "Turn off two-factor authentication (OPTIONAL policy only)")
    public ResponseEntity<AuthResponse> unenroll(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody VerificationRequest request) {
        return noStore(twoFactorService.unenroll(user.id(), request));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
