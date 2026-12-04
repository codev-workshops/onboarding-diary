package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.TotpCodeVerifier;
import jakarta.mail.BodyPart;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * V2QA-01: one cross-feature journey through the V2 account and work-management features, with every
 * email delivered to GreenMail, plus the security regressions (secret-free logs, {@code no-store}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class V2ReleaseRegressionIntegrationTest {

    private static final String PASSWORD = "Welcome1";
    private static final String NEW_PASSWORD = "Brand-new2";
    private static final String SMTP_PASSWORD = "mail-secret";
    private static final int PORT = freePort();
    private static final GreenMail GREEN_MAIL = new GreenMail(new ServerSetup(PORT, "127.0.0.1", ServerSetup.PROTOCOL_SMTP))
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("mailer", SMTP_PASSWORD));
    private static final Pattern VERIFY_LINK = Pattern.compile("/verify-email\\?token=([A-Za-z0-9_-]+)");
    private static final Pattern RESET_LINK = Pattern.compile("/reset-password\\?token=([A-Za-z0-9_-]+)");

    static {
        GREEN_MAIL.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        if (System.getenv("SPRING_DATASOURCE_URL") == null) {
            registry.add("spring.datasource.url",
                    () -> "jdbc:h2:mem:v2-release-test;MODE=STRICT;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            registry.add("spring.datasource.username", () -> "sa");
            registry.add("spring.datasource.password", () -> "");
        }
        registry.add("app.mail.host", () -> "127.0.0.1");
        registry.add("app.mail.port", () -> PORT);
        registry.add("app.mail.security", () -> "NONE");
        registry.add("app.mail.username", () -> "mailer");
        registry.add("app.mail.password", () -> SMTP_PASSWORD);
        registry.add("app.mail.from-address", () -> "noreply@onboardingdiary.local");
        registry.add("app.public-base-url", () -> "http://localhost:5173");
        registry.add("app.security.email-verification.enabled", () -> "true");
    }

    @AfterAll
    static void stopServer() {
        GREEN_MAIL.stop();
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository categoryRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TotpCodeVerifier verifier;

    @Test
    void signupVerifyEnrollResetAdminDetailThenLinkedTaskOnBoardAndDashboard(CapturedOutput output) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "v2-admin-" + suffix + "@example.com";
        String email = "v2-recruit-" + suffix + "@example.com";
        List<String> secrets = new java.util.ArrayList<>(List.of(PASSWORD, NEW_PASSWORD, SMTP_PASSWORD));

        // Admin: signs up and verifies like everyone else, then is promoted (bootstrap step outside the API).
        String admin = signUpAndVerify(adminEmail, secrets);
        promote(adminEmail, UserRole.ADMIN);
        admin = login(adminEmail, PASSWORD).get("token").asText();

        // 1. Signup → EMAIL_VERIFICATION with restricted access → verify from the emailed link → PENDING.
        JsonNode signup = json(postJson("/api/auth/signup", null,
                Map.of("name", "Vera Recruit", "email", email, "password", PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")));
        assertThat(signup.get("user").get("role").asText()).isEqualTo("EMAIL_VERIFICATION");
        String session = signup.get("token").asText();
        getAs("/api/tasks", session).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("EMAIL_NOT_VERIFIED"));
        String verifyToken = latestToken(email, VERIFY_LINK);
        secrets.add(verifyToken);
        JsonNode verified = json(postJson("/api/account/verify-email", session,
                Map.of("token", verifyToken, "password", PASSWORD)).andExpect(status().isOk()));
        assertThat(verified.get("user").get("role").asText()).isEqualTo("PENDING");

        // 2. Admin activates the account as a Recruit; the dashboard System row reflects the queue.
        UUID recruitId = user(email).getId();
        assertThat(dashboard(admin).get("system").get("pendingAccounts").asLong()).isPositive();
        UUID engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow().getId();
        send(patch("/api/admin/users/" + recruitId), admin,
                Map.of("role", "RECRUIT", "departmentId", engineering, "version", user(email).getVersion()))
                .andExpect(status().isOk());

        // 3. TOTP enrollment with recovery codes; enrollment rotates the session.
        String recruit = login(email, PASSWORD).get("token").asText();
        JsonNode setup = json(postJson("/api/account/totp/enrollment/start", recruit, Map.of())
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")));
        String totpSecret = setup.get("manualKey").asText();
        secrets.add(totpSecret);
        long enrollStep = TotpCodeVerifier.stepAt(Instant.now());
        JsonNode enrolled = json(postJson("/api/account/totp/enrollment/confirm", recruit,
                Map.of("code", verifier.generate(totpSecret, enrollStep))).andExpect(status().isOk()));
        assertThat(enrolled.get("recoveryCodes")).hasSize(10);
        enrolled.get("recoveryCodes").forEach(code -> secrets.add(code.asText()));
        getAs("/api/account/me", recruit).andExpect(status().isUnauthorized());
        String enrolledSession = enrolled.get("token").asText();
        allowStepReuse(email);

        // 4. Forgot password → emailed link → reset needs the second factor → old sessions revoked.
        postJson("/api/auth/password-reset/request", null, Map.of("email", email)).andExpect(status().isAccepted());
        String resetToken = latestToken(email, RESET_LINK);
        secrets.add(resetToken);
        getAs("/api/auth/password-reset/" + resetToken, null).andExpect(jsonPath("$.totpRequired").value(true));
        postJson("/api/auth/password-reset/confirm", null, Map.of("token", resetToken, "newPassword", NEW_PASSWORD,
                "code", verifier.generate(totpSecret, TotpCodeVerifier.stepAt(Instant.now()))))
                .andExpect(status().is2xxSuccessful());
        getAs("/api/account/me", enrolledSession).andExpect(status().isUnauthorized());
        allowStepReuse(email);

        // 5. Sign-in with the new password asks for the second factor before any JWT is issued.
        JsonNode challenge = login(email, NEW_PASSWORD);
        assertThat(challenge.get("status").asText()).isEqualTo("TOTP_REQUIRED");
        assertThat(challenge.has("token")).isFalse();
        recruit = json(postJson("/api/auth/login/verify", null, Map.of(
                "challengeToken", challenge.get("challengeToken").asText(),
                "code", verifier.generate(totpSecret, TotpCodeVerifier.stepAt(Instant.now()))))
                .andExpect(status().isOk())).get("token").asText();

        // 6. Admin User Account Detail: facts only, never secrets, and not cacheable.
        String detail = getAs("/api/admin/users/" + recruitId, admin)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse().getContentAsString();
        JsonNode detailJson = objectMapper.readTree(detail);
        assertThat(detailJson.get("twoFactor").get("enrolled").asBoolean()).isTrue();
        assertThat(detailJson.hasNonNull("emailVerifiedAt")).isTrue();
        assertThat(detail).doesNotContainIgnoringCase("hash").doesNotContain(totpSecret)
                .doesNotContain(user(email).getPasswordHash());

        // 7. Work management: an open issue linked to a task blocks it on the board and dashboard.
        UUID category = categoryRepository.findByCode("TRAINING").orElseThrow().getId();
        Map<String, Object> newTask = new HashMap<>(Map.of(
                "entryDate", LocalDate.now().toString(), "title", "Set up VPN", "description", "Needs VPN access",
                "categoryId", category, "priority", "HIGH", "initialStatus", "TODO",
                "dueDate", LocalDate.now().minusDays(7).toString()));
        JsonNode task = json(postJson("/api/tasks", recruit, newTask).andExpect(status().isCreated()));
        JsonNode linked = json(postJson("/api/tasks/" + task.get("id").asText() + "/links", recruit, Map.of(
                "version", task.get("version").asLong(),
                "newIssue", Map.of("entryDate", LocalDate.now().toString(), "title", "VPN token expired",
                        "description", "Cannot connect", "severity", "HIGH")))
                .andExpect(status().is2xxSuccessful()));
        assertThat(linked.get("status").asText()).isEqualTo("BLOCKED");

        JsonNode board = json(getAs("/api/tasks/board", recruit).andExpect(status().isOk()));
        assertThat(column(board, "BLOCKED").get("tasks").get(0).get("title").asText()).isEqualTo("Set up VPN");
        assertThat(column(board, "BLOCKED").get("tasks").get(0).get("overdue").asBoolean()).isTrue();
        JsonNode managerView = json(getAs("/api/tasks/board?assignee_id=" + recruitId, admin).andExpect(status().isOk()));
        assertThat(column(managerView, "BLOCKED").get("total").asLong()).isEqualTo(1);
        assertThat(managerView.toString()).doesNotContain("\"DRAFT\"");
        JsonNode recruitDashboard = dashboard(recruit);
        assertThat(recruitDashboard.get("tasks").get("blocked").asLong()).isEqualTo(1);
        assertThat(recruitDashboard.get("tasks").get("overdue").asLong()).isEqualTo(1);
        assertThat(recruitDashboard.get("system").isNull()).isTrue();

        // Resolving the only linked issue moves the task back out of Blocked.
        JsonNode issues = json(getAs("/api/issues", recruit).andExpect(status().isOk()));
        JsonNode issue = issues.get("content").get(0);
        send(patch("/api/issues/" + issue.get("id").asText()), recruit, Map.of(
                "status", "RESOLVED", "resolutionNotes", "Token renewed", "version", issue.get("version").asLong()))
                .andExpect(status().isOk());
        board = json(getAs("/api/tasks/board", recruit).andExpect(status().isOk()));
        assertThat(column(board, "BLOCKED").get("total").asLong()).isZero();
        assertThat(column(board, "IN_PROGRESS").get("tasks").get(0).get("title").asText()).isEqualTo("Set up VPN");

        // History records the link.
        String history = getAs("/api/tasks/" + task.get("id").asText() + "/history", recruit)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(history).contains("VPN token expired");

        // 8. No password, token, TOTP secret, recovery code or SMTP credential is ever logged.
        String logs = output.getAll();
        assertThat(logs).isNotBlank();
        secrets.forEach(secret -> assertThat(logs).as("logs must not contain a secret").doesNotContain(secret));
    }

    // ---------------------------------------------------------------- helpers

    private String signUpAndVerify(String email, List<String> secrets) throws Exception {
        String token = json(postJson("/api/auth/signup", null, Map.of("name", "Ada Admin", "email", email, "password", PASSWORD))
                .andExpect(status().isCreated())).get("token").asText();
        String link = latestToken(email, VERIFY_LINK);
        secrets.add(link);
        return json(postJson("/api/account/verify-email", token, Map.of("token", link, "password", PASSWORD))
                .andExpect(status().isOk())).get("token").asText();
    }

    private void promote(String email, UserRole role) {
        User user = user(email);
        user.setRole(role);
        userRepository.saveAndFlush(user);
    }

    /** Lets the next code reuse the current 30-second TOTP step, so the journey needs no real waiting. */
    private void allowStepReuse(String email) {
        jdbcTemplate.update("update user_totp set last_used_step = 0 where user_id = ?", user(email).getId().toString());
    }

    private JsonNode dashboard(String token) throws Exception {
        return json(getAs("/api/dashboard", token).andExpect(status().isOk()));
    }

    private static JsonNode column(JsonNode board, String status) {
        for (JsonNode column : board.get("columns")) {
            if (status.equals(column.get("status").asText())) {
                return column;
            }
        }
        throw new AssertionError("No board column " + status);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions postJson(String path, String token, Object body) throws Exception {
        return send(post(path), token, body);
    }

    private ResultActions getAs(String path, String token) throws Exception {
        return send(get(path), token, null);
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private JsonNode login(String email, String password) throws Exception {
        return json(postJson("/api/auth/login", null, Map.of("email", email, "password", password))
                .andExpect(status().isOk()));
    }

    private User user(String email) {
        return userRepository.findByEmailIgnoreCase(email).orElseThrow();
    }

    private String latestToken(String address, Pattern pattern) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        String found = null;
        while (found == null && System.currentTimeMillis() < deadline) {
            List<MimeMessage> messages = Arrays.stream(GREEN_MAIL.getReceivedMessages())
                    .filter(m -> recipientMatches(m, address))
                    .toList();
            for (MimeMessage message : messages) {
                Matcher matcher = pattern.matcher(text(message));
                if (matcher.find()) {
                    found = matcher.group(1);
                }
            }
            if (found == null) {
                Thread.sleep(50);
            }
        }
        assertThat(found).as("link emailed to " + address).isNotNull();
        return found;
    }

    private static boolean recipientMatches(MimeMessage message, String address) {
        try {
            return Arrays.stream(message.getRecipients(Message.RecipientType.TO))
                    .anyMatch(a -> a.toString().contains(address));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String text(MimeMessage message) throws Exception {
        Object content = message.getContent();
        return content instanceof String s ? s : text((Multipart) content);
    }

    private static String text(Multipart multipart) throws Exception {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < multipart.getCount(); i++) {
            BodyPart part = multipart.getBodyPart(i);
            Object content = part.getContent();
            if (content instanceof Multipart nested) {
                out.append(text(nested));
            } else if (part.isMimeType("text/plain")) {
                out.append(content);
            }
        }
        return out.toString();
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
