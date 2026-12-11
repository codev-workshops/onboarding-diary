package com.codev.diary.auth;

import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.RoleExpressions;
import com.codev.diary.users.UserProfileDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Login, signup, token refresh, profile and password flows. Public operations are listed in SecurityConfig. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse signup(@Valid @RequestBody SignupRequest request) {
        return authService.signup(request);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public void logout(@CurrentUser AuthenticatedUser caller, @Valid @RequestBody(required = false) LogoutRequest request) {
        authService.logout(caller, request);
    }

    @GetMapping("/me")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public UserProfileDto me(@CurrentUser AuthenticatedUser caller) {
        return authService.me(caller);
    }

    @PutMapping("/me")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public UserProfileDto updateMe(
            @CurrentUser AuthenticatedUser caller, @Valid @RequestBody UpdateProfileRequest request) {
        return authService.updateMe(caller, request);
    }

    @PostMapping("/password/change")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public void changePassword(
            @CurrentUser AuthenticatedUser caller, @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(caller, request);
    }

    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request);
    }

    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
    }
}
