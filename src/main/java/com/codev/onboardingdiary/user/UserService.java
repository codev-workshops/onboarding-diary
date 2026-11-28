package com.codev.onboardingdiary.user;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.common.FieldErrors;
import com.codev.onboardingdiary.config.AppProperties;
import com.codev.onboardingdiary.user.dto.PasswordChangeRequest;
import com.codev.onboardingdiary.user.dto.ProfileUpdateRequest;
import com.codev.onboardingdiary.user.dto.SignupRequest;
import com.codev.onboardingdiary.user.dto.UserResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AppProperties props;
    private final Clock clock;

    public UserService(UserRepository users, PasswordEncoder encoder, AppProperties props, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public User signup(SignupRequest req) {
        if (!props.signup().enabled()) {
            throw ApiException.forbidden("Self sign-up is disabled");
        }
        String username = req.username().toLowerCase(Locale.ROOT);
        String email = req.email().toLowerCase(Locale.ROOT);
        FieldErrors errors = new FieldErrors();
        PasswordPolicy.check(errors, "password", req.password(), username);
        errors.check(req.password().equals(req.confirmPassword()), "confirmPassword", "must match the password");
        checkStartDate(errors, req.startDate());
        errors.throwIfAny();
        checkUnique(username, email, null);
        User user = new User(username, email, encoder.encode(req.password()), req.fullName(), Role.NEW_RECRUIT);
        user.setStartDate(req.startDate());
        user.setJobTitle(req.jobTitle());
        user.setDepartment(req.department());
        users.save(user);
        log.info("New recruit signed up: {}", username);
        return user;
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return UserResponse.of(find(id));
    }

    @Transactional
    public UserResponse updateProfile(Long id, ProfileUpdateRequest req) {
        User user = find(id);
        String email = req.email().toLowerCase(Locale.ROOT);
        if (users.existsByEmailAndIdNot(email, id)) {
            throw ApiException.conflictField("email", "Email is already in use");
        }
        user.setFullName(req.fullName());
        user.setEmail(email);
        user.setJobTitle(req.jobTitle());
        user.setDepartment(req.department());
        return UserResponse.of(user);
    }

    @Transactional
    public void changePassword(Long id, PasswordChangeRequest req) {
        User user = find(id);
        FieldErrors errors = new FieldErrors();
        errors.check(encoder.matches(req.currentPassword(), user.getPasswordHash()), "currentPassword",
                "is incorrect");
        PasswordPolicy.check(errors, "newPassword", req.newPassword(), user.getUsername());
        errors.check(req.newPassword().equals(req.confirmPassword()), "confirmPassword", "must match the new password");
        errors.throwIfAny();
        user.setPasswordHash(encoder.encode(req.newPassword()));
        log.info("User {} changed their password", user.getUsername());
    }

    @Transactional
    public void recordLogin(Long id) {
        users.updateLastLogin(id, Instant.now());
    }

    void checkUnique(String username, String email, Long excludeId) {
        boolean usernameTaken = excludeId == null ? users.existsByUsername(username)
                : users.existsByUsernameAndIdNot(username, excludeId);
        if (usernameTaken) {
            throw ApiException.conflictField("username", "Username is already taken");
        }
        boolean emailTaken = excludeId == null ? users.existsByEmail(email)
                : users.existsByEmailAndIdNot(email, excludeId);
        if (emailTaken) {
            throw ApiException.conflictField("email", "Email is already in use");
        }
    }

    void checkStartDate(FieldErrors errors, LocalDate startDate) {
        if (startDate == null) {
            return;
        }
        LocalDate today = LocalDate.now(clock);
        errors.check(!startDate.isBefore(today.minusYears(1)) && !startDate.isAfter(today.plusYears(1)),
                "startDate", "must be within one year of today");
    }

    private User find(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User not found"));
    }
}
