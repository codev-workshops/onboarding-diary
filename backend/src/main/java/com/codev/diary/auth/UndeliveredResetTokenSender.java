package com.codev.diary.auth;

import com.codev.diary.users.User;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Fallback outside dev until an email sender exists: never logs the reset link, which would grant account access. */
@Component
@Profile("!dev")
class UndeliveredResetTokenSender implements ResetTokenSender {

    private static final Logger log = LoggerFactory.getLogger(UndeliveredResetTokenSender.class);

    @Override
    public void send(User user, String resetLink, Instant expiresAt) {
        log.warn("Password reset requested for user {} but no reset link delivery is configured.", user.getId());
    }
}
