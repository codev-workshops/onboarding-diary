package com.codev.diary.auth;

import com.codev.diary.users.User;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Development sender: writes the reset link to the backend log instead of emailing it. */
@Component
@Profile("dev")
class LoggingResetTokenSender implements ResetTokenSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingResetTokenSender.class);

    @Override
    public void send(User user, String resetLink, Instant expiresAt) {
        log.info("Password reset link for user {} (expires {}): {}", user.getId(), expiresAt, resetLink);
    }
}
