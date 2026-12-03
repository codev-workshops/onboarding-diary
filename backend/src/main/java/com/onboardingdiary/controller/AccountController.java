package com.onboardingdiary.controller;

import com.onboardingdiary.dto.AuthResponse;
import com.onboardingdiary.dto.ChangePasswordRequest;
import com.onboardingdiary.dto.UpdateProfileRequest;
import com.onboardingdiary.dto.UserProfileResponse;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
@Tag(name = "Account", description = "Self-service profile, password, and session revocation")
public class AccountController {

    private final AccountService accountService;

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user's profile")
    public ResponseEntity<UserProfileResponse> getMe(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(accountService.getProfile(currentUser.id()));
    }

    @PatchMapping("/me")
    @Operation(summary = "Update own name and start date (requires optimistic lock version)")
    public ResponseEntity<UserProfileResponse> updateMe(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity.ok(accountService.updateProfile(currentUser.id(), request));
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change password, revoke older tokens, and receive a fresh JWT")
    public ResponseEntity<AuthResponse> changePassword(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        return ResponseEntity.ok(accountService.changePassword(currentUser.id(), request));
    }

    @PostMapping("/revoke-sessions")
    @Operation(summary = "Immediately invalidate all active JWT sessions for the current user")
    public ResponseEntity<Void> revokeSessions(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        accountService.revokeSessions(currentUser.id());
        return ResponseEntity.noContent().build();
    }
}
