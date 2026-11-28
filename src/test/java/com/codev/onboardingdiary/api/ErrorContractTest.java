package com.codev.onboardingdiary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.security.LoginThrottle;
import com.codev.onboardingdiary.support.ApiTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Every error status uses one JSON shape whose requestId matches the X-Request-Id response header. */
@Import(ErrorContractTest.FailingController.class)
class ErrorContractTest extends ApiTestBase {

    @RestController
    static class FailingController {
        @GetMapping("/api/test/boom")
        String boom() {
            throw new IllegalStateException("database password=hunter2 leaked in exception text");
        }

        @GetMapping("/api/test/teapot")
        String teapot() {
            throw new ResponseStatusException(HttpStatus.I_AM_A_TEAPOT);
        }

        @GetMapping("/api/test/header")
        String header(@org.springframework.web.bind.annotation.RequestHeader("X-Required") String value) {
            return value;
        }

        @GetMapping("/api/test/stale")
        String stale() {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(
                    "com.codev.onboardingdiary.task.Task", 42L);
        }

        @GetMapping("/api/test/constraint")
        String constraint() {
            throw new org.springframework.dao.DataIntegrityViolationException("could not execute statement",
                    new java.sql.SQLIntegrityConstraintViolationException(
                            "Unique index violation: PUBLIC.UX_USERS_EMAIL ON PUBLIC.USERS(EMAIL) VALUES ('leak@example.com')"));
        }
    }

    @Autowired
    LoginThrottle throttle;

    @BeforeEach
    void reset() {
        throttle.reset();
    }

    private JsonNode expect(MockHttpServletRequestBuilder request, int status) throws Exception {
        MvcResult result = mvc.perform(request.header("X-Request-Id", "contract-" + status))
                .andExpect(status().is(status)).andReturn();
        JsonNode body = json(result);
        assertThat(body.fieldNames()).toIterable()
                .containsExactly("timestamp", "status", "error", "message", "path", "requestId", "fieldErrors");
        assertThat(body.get("status").asInt()).isEqualTo(status);
        assertThat(body.get("error").asText()).isEqualTo(HttpStatus.valueOf(status).getReasonPhrase());
        assertThat(body.get("message").asText()).isNotBlank();
        assertThat(body.get("path").asText()).startsWith("/api/");
        assertThat(body.get("requestId").asText()).isEqualTo("contract-" + status)
                .isEqualTo(result.getResponse().getHeader("X-Request-Id"));
        assertThat(body.get("fieldErrors").isArray()).isTrue();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("Exception", "at com.", "hunter2");
        return body;
    }

    @Test
    void badRequests() throws Exception {
        assertThat(expect(post("ananya", "/api/tasks", Map.of()), 400).get("fieldErrors").size()).isPositive();
        expect(as("ananya", MockMvcRequestBuilders.post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\": ")), 400);
        JsonNode badEnum = expect(post("ananya", "/api/tasks", Map.of("title", "x", "taskDate", today(),
                "priority", "URGENT")), 400);
        assertThat(badEnum.at("/fieldErrors/0/field").asText()).isEqualTo("priority");
        assertThat(expect(get("ananya", "/api/tasks?status=NOPE"), 400).at("/fieldErrors/0/field").asText())
                .isEqualTo("status");
        assertThat(expect(get("ananya", "/api/tasks?from=2026-13-45"), 400).at("/fieldErrors/0/message").asText())
                .contains("yyyy-MM-dd");
        expect(get("rahul", "/api/reports/team?from=" + today()), 400);
    }

    @Test
    void authErrors() throws Exception {
        expect(MockMvcRequestBuilders.get("/api/auth/me"), 401);
        expect(get("ananya", "/api/admin/users"), 403);
        expect(get("ananya", "/api/recruits/{id}/overview", id("daniel")), 403);
        JsonNode csrfDenied = expect(MockMvcRequestBuilders.post("/api/tasks")
                .with(SecurityMockMvcRequestPostProcessors.user(new AppUserDetails(user("ananya")))).contentType(MediaType.APPLICATION_JSON)
                .content("{}"), 403);
        assertThat(csrfDenied.get("message").asText()).contains("CSRF");
    }

    @Test
    void notFoundAndMethodNotAllowed() throws Exception {
        expect(get("ananya", "/api/tasks/999999"), 404);
        expect(get("ananya", "/api/does-not-exist"), 404);
        expect(delete("admin", "/api/dashboard"), 405);
        // 406: the client refuses JSON, so only the status and correlation header can be sent.
        mvc.perform(as("admin", MockMvcRequestBuilders.get("/api/dashboard").accept(MediaType.APPLICATION_XML)))
                .andExpect(status().isNotAcceptable())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .exists("X-Request-Id"));
    }

    @Test
    void conflicts() throws Exception {
        expect(post("admin", "/api/admin/users", Map.of("fullName", "Dup", "username", "ananya",
                "email", "dup@example.com", "role", "NEW_RECRUIT", "password", "Welcome123")), 409);
        JsonNode task = json(mvc.perform(post("ananya", "/api/tasks", Map.of("title", "v", "taskDate", today())))
                .andReturn());
        expect(put("ananya", "/api/tasks/" + task.get("id").asLong(), Map.of("title", "v2", "taskDate", today(),
                "version", task.get("version").asInt() + 5)), 409);
        expect(put("admin", "/api/admin/users/" + id("rahul") + "/status", Map.of("enabled", false)), 409);
    }

    @Test
    void tooManyRequests() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(login("wrong-pass-9")).andExpect(status().isUnauthorized());
        }
        expect(login("Password123"), 429);
    }

    private MockHttpServletRequestBuilder login(String password) throws Exception {
        return MockMvcRequestBuilders.post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("username", "meera", "password", password)))
                .with(r -> {
                    r.setRemoteAddr("10.66.0.1");
                    return r;
                });
    }

    @Test
    void serverErrorsNeverLeakDetails() throws Exception {
        JsonNode body = expect(get("admin", "/api/test/boom"), 500);
        assertThat(body.get("message").asText()).isEqualTo("An unexpected error occurred");
        expect(get("admin", "/api/test/teapot"), 418);
    }

    @Test
    void persistenceConflictsAreCleanConflicts() throws Exception {
        JsonNode stale = expect(get("admin", "/api/test/stale"), 409);
        assertThat(stale.get("message").asText()).doesNotContain("Task", "42");
        JsonNode dup = expect(get("admin", "/api/test/constraint"), 409);
        assertThat(dup.toString()).doesNotContain("UX_USERS", "leak@example.com", "PUBLIC");
    }

    @Test
    void otherSpringMvcBindingErrorsAreClientErrors() throws Exception {
        expect(get("admin", "/api/test/header"), 400);
    }

    @Test
    void malformedBodiesAndParameters() throws Exception {
        expect(as("ananya", MockMvcRequestBuilders.post("/api/tasks").contentType(MediaType.APPLICATION_JSON)), 400);
        expect(as("ananya", MockMvcRequestBuilders.post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("[]")), 400);
        JsonNode wrongType = expect(as("ananya", MockMvcRequestBuilders.post("/api/tasks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"taskDate\":\"" + today() + "\",\"timeSpentMinutes\":\"abc\"}")), 400);
        assertThat(wrongType.at("/fieldErrors/0/field").asText()).isEqualTo("timeSpentMinutes");
        JsonNode badDate = expect(as("ananya", MockMvcRequestBuilders.post("/api/tasks")
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"t\",\"taskDate\":\"2026-02-30\"}")), 400);
        assertThat(badDate.at("/fieldErrors/0/field").asText()).isEqualTo("taskDate");
        assertThat(badDate.at("/fieldErrors/0/message").asText()).contains("yyyy-MM-dd");
        JsonNode badTags = expect(as("ananya", MockMvcRequestBuilders.post("/api/tasks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"taskDate\":\"" + today() + "\",\"tags\":{\"a\":1}}")), 400);
        assertThat(badTags.at("/fieldErrors/0/field").asText()).isEqualTo("tags");
        expect(as("ananya", MockMvcRequestBuilders.post("/api/tasks").contentType(MediaType.TEXT_PLAIN)
                .content("title=x")), 415);
        assertThat(expect(get("ananya", "/api/tasks/abc"), 400).at("/fieldErrors/0/field").asText()).isEqualTo("id");
        expect(get("ananya", "/api/tasks/99999999999999999999"), 400);
        expect(get("ananya", "/api/tasks?page=2147483648"), 400);
        expect(get("ananya", "/api/tasks?size=0"), 400);
        expect(get("rahul", "/api/reports/team?from=" + today() + "&to=" + today() + "&format=csv&recruitIds=x"), 400);
        expect(get("rahul", "/api/reports/team?from=" + today() + "&to=" + today() + "&format=docx"), 400);
        expect(get("ananya", "/api/analytics/recruits/abc"), 400);
    }

    @Test
    void requestIdIsGeneratedWhenAbsentAndSanitisedWhenUnsafe() throws Exception {
        String generated = mvc.perform(MockMvcRequestBuilders.get("/api/auth/config")).andReturn().getResponse()
                .getHeader("X-Request-Id");
        assertThat(generated).matches("[0-9a-f-]{36}");
        String unsafe = mvc.perform(MockMvcRequestBuilders.get("/api/auth/config")
                .header("X-Request-Id", "abc<script>\r\nInjected: 1" + "z".repeat(80))).andReturn().getResponse()
                .getHeader("X-Request-Id");
        assertThat(unsafe).startsWith("abcscriptInjected1").hasSize(64).matches("[A-Za-z0-9-]+");
        for (String page : List.of("/login.html", "/api/auth/csrf")) {
            assertThat(mvc.perform(MockMvcRequestBuilders.get(page).header("X-Request-Id", "keep-me-42"))
                    .andReturn().getResponse().getHeader("X-Request-Id")).isEqualTo("keep-me-42");
        }
    }
}
