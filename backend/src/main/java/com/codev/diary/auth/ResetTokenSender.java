package com.codev.diary.auth;

import com.codev.diary.users.User;
import java.time.Instant;

/** Delivers password reset links (G10); swap the dev logger for an email sender in production. */
public interface ResetTokenSender {

    void send(User user, String resetLink, Instant expiresAt);
}
