package com.codev.onboardingdiary.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.security.LoginThrottle;
import com.codev.onboardingdiary.support.ApiTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@ExtendWith(OutputCaptureExtension.class)
class AuditLoggingTest extends ApiTestBase {

    private static final String WRONG_PASSWORD = "Wr0ng-Guess-7731";
    private static final String RESET_PASSWORD = "Reset-Secret-4412";
    private static final String CREATE_PASSWORD = "Create-Secret-9902";
    private static final String DEMO_PASSWORD = "Password123";

    @Autowired
    LoginThrottle throttle;

    @BeforeEach
    void reset() {
        throttle.reset();
    }

    private MvcResult login(MockHttpSession session, Cookie xsrf, String token, String username, String password,
                            String requestId) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").session(session).cookie(xsrf)
                .header("X-XSRF-TOKEN", token).header("X-Request-Id", requestId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andReturn();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder throttledLogin(String password)
            throws Exception {
        return MockMvcRequestBuilders.post("/api/auth/login")
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("X-Request-Id", "audit-throttle").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("username", "daniel", "password", password)));
    }

    @Test
    void securityEventsAreLoggedWithCorrelationButWithoutSecrets(CapturedOutput output) throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult csrf = mvc.perform(MockMvcRequestBuilders.get("/api/auth/csrf").session(session)).andReturn();
        Cookie xsrf = csrf.getResponse().getCookie("XSRF-TOKEN");
        String maskedToken = json(csrf).get("token").asText();
        String token = xsrf.getValue();

        assertThat(login(session, xsrf, token, "ananya", WRONG_PASSWORD, "audit-fail-1").getResponse().getStatus())
                .isEqualTo(401);
        MvcResult ok = login(session, xsrf, token, "ananya", DEMO_PASSWORD, "audit-ok-1");
        assertThat(ok.getResponse().getStatus()).isEqualTo(200);
        String sessionId = ok.getRequest().getSession().getId();

        JsonNode created = json(mvc.perform(post("admin", "/api/admin/users", Map.of("fullName", "Audit Person",
                "username", "audit_person", "email", "audit_person@example.com", "role", "NEW_RECRUIT",
                "password", CREATE_PASSWORD, "managerId", id("sarah")))).andExpect(status().isCreated()).andReturn());
        long newId = created.get("id").asLong();
        mvc.perform(put("admin", "/api/admin/users/" + newId + "/password", Map.of("newPassword", RESET_PASSWORD))
                .header("X-Request-Id", "audit-reset-1")).andExpect(status().isNoContent());
        mvc.perform(put("admin", "/api/admin/users/" + newId + "/manager", Map.of("managerId", id("rahul"))))
                .andExpect(status().isOk());
        mvc.perform(put("admin", "/api/admin/users/" + newId + "/status", Map.of("enabled", false)))
                .andExpect(status().isOk());
        JsonNode u = json(mvc.perform(get("admin", "/api/admin/users/" + newId)).andReturn());
        mvc.perform(put("admin", "/api/admin/users/" + newId, Map.of("fullName", "Audit Person", "username",
                "audit_person", "email", "audit_person@example.com", "role", "MANAGER", "version",
                u.get("version").asInt()))).andExpect(status().isOk());
        mvc.perform(get("rahul", "/api/reports/team?from={f}&to={t}&format=csv", daysFromToday(-7), today()))
                .andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            mvc.perform(throttledLogin(WRONG_PASSWORD)).andExpect(status().isUnauthorized());
        }
        mvc.perform(throttledLogin(DEMO_PASSWORD)).andExpect(status().isTooManyRequests());

        String logs = output.getAll();
        assertThat(logs)
                .contains("event=auth.login.failure username=ananya", "reason=bad_credentials")
                .contains("event=auth.login.success username=ananya role=NEW_RECRUIT")
                .contains("event=auth.login.throttled username=daniel")
                .contains("event=admin.user.created actor=admin target=audit_person role=NEW_RECRUIT manager=sarah")
                .contains("event=admin.user.password_reset actor=admin target=audit_person")
                .contains("event=manager.assignment.changed actor=admin recruit=audit_person from=sarah to=rahul")
                .contains("event=admin.user.disabled actor=admin target=audit_person")
                .contains("event=admin.user.role_changed actor=admin target=audit_person from=NEW_RECRUIT to=MANAGER")
                .contains("event=manager.assignment.changed actor=admin recruit=audit_person from=rahul to=-")
                .contains("event=report.exported actor=rahul format=CSV scope=TEAM subject=rahul");
        assertThat(logs).containsPattern("rid=audit-ok-1\\].*event=auth.login.success")
                .containsPattern("rid=audit-reset-1\\] \\[user=admin\\].*event=admin.user.password_reset");
        assertThat(logs).doesNotContain(WRONG_PASSWORD, RESET_PASSWORD, CREATE_PASSWORD, DEMO_PASSWORD, token,
                maskedToken, "JSESSIONID", "XSRF-TOKEN");
        if (sessionId.length() >= 16) {
            assertThat(logs).doesNotContain(sessionId);
        }
    }
}
