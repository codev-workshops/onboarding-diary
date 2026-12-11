package com.codev.diary.auth;

import static org.assertj.core.api.Assertions.assertThatCode;

import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LoggingResetTokenSenderTest {

    @Test
    void logsWithoutFailing() {
        User user = new User("a@example.test", "hash", "A", Role.RECRUIT);
        assertThatCode(() -> new LoggingResetTokenSender().send(user, "http://x/reset?token=t", Instant.now()))
                .doesNotThrowAnyException();
    }
}
