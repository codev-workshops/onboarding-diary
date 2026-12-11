package com.codev.diary.auth;

import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.login;
import static com.codev.diary.support.AuthTestSupport.signup;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.users.User;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetFlowTest {

    private static final String NEW_PASSWORD = "Brand-new-pass7";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ResetTokenSender resetTokenSender;

    @BeforeEach
    void reset() {
        clearInvocations(resetTokenSender);
    }

    private static MockHttpServletRequestBuilder postJson(String url, Object body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(json(body));
    }

    @Test
    void unknownEmailStillReturnsAcceptedWithoutSending() throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/password/forgot", Map.of("email", uniqueEmail())))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
        verify(resetTokenSender, never()).send(any(), any(), any());
    }

    @Test
    void inactiveUserDoesNotReceiveLink() throws Exception {
        String email = uniqueEmail();
        signup(mockMvc, email, DEV_PASSWORD);
        jdbcTemplate.update("UPDATE users SET active = FALSE WHERE email = ?", email);

        mockMvc.perform(postJson("/api/v1/auth/password/forgot", Map.of("email", email)))
                .andExpect(status().isAccepted());
        verify(resetTokenSender, never()).send(any(), any(), any());
    }

    @Test
    void resetTokenChangesPasswordOnceAndRevokesSessions() throws Exception {
        String email = uniqueEmail();
        String refresh = signup(mockMvc, email, DEV_PASSWORD).get("refreshToken").asString();

        String token = requestToken(email);
        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());

        login(mockMvc, email, NEW_PASSWORD);
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", refresh)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("token"));
    }

    @Test
    void oldDeviceTokenAfterResetDoesNotEndNewSessions() throws Exception {
        String email = uniqueEmail();
        String oldDevice = signup(mockMvc, email, DEV_PASSWORD).get("refreshToken").asString();
        String token = requestToken(email);
        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        String newDevice = login(mockMvc, email, NEW_PASSWORD).get("refreshToken").asString();

        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", oldDevice)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", newDevice)))
                .andExpect(status().isOk());
    }

    @Test
    void newRequestInvalidatesOlderTokens() throws Exception {
        String email = uniqueEmail();
        signup(mockMvc, email, DEV_PASSWORD);
        String older = requestToken(email);
        clearInvocations(resetTokenSender);
        String newer = requestToken(email);

        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", older, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", newer, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());
    }

    @Test
    void expiredOrUnknownTokenIsRejected() throws Exception {
        String email = uniqueEmail();
        signup(mockMvc, email, DEV_PASSWORD);
        String token = requestToken(email);
        jdbcTemplate.update(
                "UPDATE password_reset_tokens SET expires_at = ? WHERE token_hash = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
                TokenHashing.sha256(token));

        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", "nope", "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tokenOfDeactivatedUserIsRejected() throws Exception {
        String email = uniqueEmail();
        signup(mockMvc, email, DEV_PASSWORD);
        String token = requestToken(email);
        jdbcTemplate.update("UPDATE users SET active = FALSE WHERE email = ?", email);

        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resetValidatesPasswordPolicy() throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", "abc", "newPassword", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"));
        mockMvc.perform(postJson("/api/v1/auth/password/forgot", Map.of("email", "bad")))
                .andExpect(status().isBadRequest());
    }

    private String requestToken(String email) throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/password/forgot", Map.of("email", email.toUpperCase())))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
        ArgumentCaptor<User> user = ArgumentCaptor.forClass(User.class);
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(resetTokenSender, times(1)).send(user.capture(), link.capture(), any());
        assertThat(user.getValue().getEmail()).isEqualTo(email);
        assertThat(link.getValue()).startsWith("http://localhost:3000/reset-password?token=");
        String token = link.getValue().substring(link.getValue().indexOf("token=") + "token=".length());
        List<String> stored = jdbcTemplate.queryForList("SELECT token_hash FROM password_reset_tokens", String.class);
        assertThat(stored).contains(TokenHashing.sha256(token)).doesNotContain(token);
        return token;
    }
}
