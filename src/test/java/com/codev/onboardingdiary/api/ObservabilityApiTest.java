package com.codev.onboardingdiary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.observability.AppMetrics;
import com.codev.onboardingdiary.security.LoginThrottle;
import com.codev.onboardingdiary.support.ApiTestBase;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class ObservabilityApiTest extends ApiTestBase {

    @Autowired
    MeterRegistry registry;

    @Autowired
    LoginThrottle throttle;

    @BeforeEach
    void reset() {
        throttle.reset();
    }

    @Test
    void healthProbesArePublicButDetailsAreAdminOnly() throws Exception {
        for (String path : new String[] {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            mvc.perform(MockMvcRequestBuilders.get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist())
                    .andExpect(header().exists("X-Request-Id"));
        }
        mvc.perform(MockMvcRequestBuilders.head("/actuator/health")).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.head("/actuator/info")).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.head("/actuator/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(get("admin", "/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.db.status").value("UP"));
        mvc.perform(get("ananya", "/actuator/health")).andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void loginRedirectIsRelativeSoItWorksBehindTlsProxies() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/recruit/dashboard.html")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/login.html"));
    }

    @Test
    void infoExposesAppAndJavaWithoutSecrets() throws Exception {
        String body = mvc.perform(MockMvcRequestBuilders.get("/actuator/info")).andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("onboarding-diary"))
                .andExpect(jsonPath("$.app.version").isNotEmpty())
                .andExpect(jsonPath("$.app.mode").value("test"))
                .andExpect(jsonPath("$.app.profiles[0]").value("test"))
                .andExpect(jsonPath("$.java.version").isNotEmpty())
                .andReturn().getResponse().getContentAsString().toLowerCase();
        assertThat(body).doesNotContain("password", "jdbc", "secret", "datasource");
    }

    @Test
    void metricsAreAdminOnlyAndSensitiveEndpointsAreNotExposed() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/actuator/metrics")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.requestId").isNotEmpty());
        mvc.perform(get("rahul", "/actuator/metrics")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mvc.perform(get("admin", "/actuator/metrics")).andExpect(status().isOk())
                .andExpect(jsonPath("$.names", hasItems(AppMetrics.LOGINS, AppMetrics.ENTRIES_CREATED,
                        AppMetrics.REPORTS_EXPORTED, AppMetrics.SEARCH_DURATION, "http.server.requests")));
        for (String path : new String[] {"/actuator/env", "/actuator/beans", "/actuator/configprops",
                "/actuator/heapdump", "/actuator/threaddump", "/actuator/loggers", "/actuator/mappings",
                "/actuator/shutdown"}) {
            mvc.perform(MockMvcRequestBuilders.get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get("admin", path)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Resource not found"));
        }
    }

    private MockHttpServletRequestBuilder login(String username, String password) throws Exception {
        return MockMvcRequestBuilders.post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("username", username, "password", password)))
                .with(r -> {
                    r.setRemoteAddr("10.42.0.7");
                    return r;
                });
    }

    private double count(String name, String... tags) {
        return registry.get(name).tags(tags).counter().count();
    }

    @Test
    void loginCountersByOutcome() throws Exception {
        double success = count(AppMetrics.LOGINS, "outcome", "success");
        double failure = count(AppMetrics.LOGINS, "outcome", "failure");
        double throttled = count(AppMetrics.LOGINS, "outcome", "throttled");
        mvc.perform(login("ananya", "Password123")).andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            mvc.perform(login("daniel", "wrong-pass-1")).andExpect(status().isUnauthorized());
        }
        mvc.perform(login("daniel", "Password123")).andExpect(status().isTooManyRequests());
        assertThat(count(AppMetrics.LOGINS, "outcome", "success")).isEqualTo(success + 1);
        assertThat(count(AppMetrics.LOGINS, "outcome", "failure")).isEqualTo(failure + 5);
        assertThat(count(AppMetrics.LOGINS, "outcome", "throttled")).isEqualTo(throttled + 1);
        mvc.perform(get("admin", "/actuator/metrics/" + AppMetrics.LOGINS + "?tag=outcome:throttled"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.measurements[0].value").isNumber());
    }

    @Test
    void entryReportAndSearchMetrics() throws Exception {
        double tasks = count(AppMetrics.ENTRIES_CREATED, "type", "task");
        double issues = count(AppMetrics.ENTRIES_CREATED, "type", "issue");
        double notes = count(AppMetrics.ENTRIES_CREATED, "type", "note");
        double feedback = count(AppMetrics.ENTRIES_CREATED, "type", "feedback");
        mvc.perform(post("ananya", "/api/tasks", Map.of("title", "Metric task", "taskDate", today())))
                .andExpect(status().isCreated());
        mvc.perform(post("ananya", "/api/issues", Map.of("title", "Metric issue", "issueDate", today(),
                "category", "ACCESS", "severity", "LOW"))).andExpect(status().isCreated());
        mvc.perform(post("ananya", "/api/notes", Map.of("title", "Metric note", "content", "c", "noteDate", today())))
                .andExpect(status().isCreated());
        mvc.perform(post("rahul", "/api/feedback", Map.of("recruitId", id("ananya"), "content", "Nice",
                "feedbackDate", today(), "source", "MANAGER", "sentiment", "POSITIVE"))).andExpect(status().isCreated());
        assertThat(count(AppMetrics.ENTRIES_CREATED, "type", "task")).isEqualTo(tasks + 1);
        assertThat(count(AppMetrics.ENTRIES_CREATED, "type", "issue")).isEqualTo(issues + 1);
        assertThat(count(AppMetrics.ENTRIES_CREATED, "type", "note")).isEqualTo(notes + 1);
        assertThat(count(AppMetrics.ENTRIES_CREATED, "type", "feedback")).isEqualTo(feedback + 1);

        double csvRecruit = count(AppMetrics.REPORTS_EXPORTED, "format", "csv", "scope", "recruit");
        double pdfTeam = count(AppMetrics.REPORTS_EXPORTED, "format", "pdf", "scope", "team");
        mvc.perform(get("rahul", "/api/reports/recruits/{id}?from={f}&to={t}&format=csv", id("ananya"),
                daysFromToday(-30), today())).andExpect(status().isOk());
        mvc.perform(get("rahul", "/api/reports/team?from={f}&to={t}&format=pdf", daysFromToday(-30), today()))
                .andExpect(status().isOk());
        assertThat(count(AppMetrics.REPORTS_EXPORTED, "format", "csv", "scope", "recruit")).isEqualTo(csvRecruit + 1);
        assertThat(count(AppMetrics.REPORTS_EXPORTED, "format", "pdf", "scope", "team")).isEqualTo(pdfTeam + 1);

        long searches = registry.get(AppMetrics.SEARCH_DURATION).timer().count();
        mvc.perform(get("ananya", "/api/search?q=payments")).andExpect(status().isOk());
        mvc.perform(get("ananya", "/api/search?types=bogus")).andExpect(status().isBadRequest());
        assertThat(registry.get(AppMetrics.SEARCH_DURATION).timer().count()).isEqualTo(searches + 2);
    }
}
