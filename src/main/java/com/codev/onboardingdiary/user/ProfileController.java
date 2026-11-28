package com.codev.onboardingdiary.user;

import com.codev.onboardingdiary.security.CurrentUser;
import com.codev.onboardingdiary.user.dto.PasswordChangeRequest;
import com.codev.onboardingdiary.user.dto.ProfileUpdateRequest;
import com.codev.onboardingdiary.user.dto.UserResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final UserService userService;

    public ProfileController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public UserResponse get() {
        return userService.get(CurrentUser.get().getId());
    }

    @PutMapping
    public UserResponse update(@Valid @RequestBody ProfileUpdateRequest req) {
        return userService.updateProfile(CurrentUser.get().getId(), req);
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody PasswordChangeRequest req) {
        userService.changePassword(CurrentUser.get().getId(), req);
        return ResponseEntity.noContent().build();
    }
}
