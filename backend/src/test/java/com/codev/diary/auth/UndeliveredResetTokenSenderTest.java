package com.codev.diary.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class UndeliveredResetTokenSenderTest {

    @Test
    void doesNotLogTheResetLink(CapturedOutput output) {
        User user = new User("a@example.test", "hash", "A", Role.RECRUIT);
        new UndeliveredResetTokenSender().send(user, "http://x/reset?token=secret-token", Instant.now());
        assertThat(output).contains("no reset link delivery is configured").doesNotContain("secret-token");
    }
}
