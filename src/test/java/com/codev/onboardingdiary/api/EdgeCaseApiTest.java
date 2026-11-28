package com.codev.onboardingdiary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.security.LoginThrottle;
import com.codev.onboardingdiary.support.ApiTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.Cookie;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Date-range, missing-start-date, zero-data and session-lifecycle edge cases. */
class EdgeCaseApiTest extends ApiTestBase {

    @Autowired
    LoginThrottle throttle;

    @BeforeEach
    void reset() {
        throttle.reset();
    }

    @Test
    void fromAfterToIsRejectedEverywhereAndSameDayIsAllowed() throws Exception {
        String later = today();
        String earlier = daysFromToday(-1);
        String[][] endpoints = {
                {"ananya", "/api/tasks?from=%s&to=%s"},
                {"ananya", "/api/issues?from=%s&to=%s"},
                {"ananya", "/api/feedback?from=%s&to=%s"},
                {"ananya", "/api/notes?from=%s&to=%s"},
                {"ananya", "/api/search?from=%s&to=%s"},
                {"ananya", "/api/analytics/recruits/" + id("ananya") + "?from=%s&to=%s"},
                {"rahul", "/api/analytics/team?from=%s&to=%s"},
                {"ananya", "/api/reports/recruits/" + id("ananya") + "?format=csv&from=%s&to=%s"},
                {"rahul", "/api/reports/team?format=pdf&from=%s&to=%s"}};
        for (String[] e : endpoints) {
            mvc.perform(get(e[0], e[1].formatted(later, earlier))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("from"))
                    .andExpect(jsonPath("$.requestId").isNotEmpty());
            mvc.perform(get(e[0], e[1].formatted(later, later))).andExpect(status().isOk());
        }
    }

    @Test
    void recruitWithoutStartDateOrEntriesWorksEverywhere() throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("fullName", "No Start", "username", "nostart",
                "email", "nostart@example.com", "role", "NEW_RECRUIT", "password", "Welcome123",
                "managerId", id("rahul")));
        mvc.perform(post("admin", "/api/admin/users", body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.startDate").doesNotExist());
        Long id = id("nostart");

        mvc.perform(get("nostart", "/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingDay").doesNotExist())
                .andExpect(jsonPath("$.recentActivity.length()").value(0));
        JsonNode analytics = json(mvc.perform(get("nostart", "/api/analytics/recruits/" + id))
                .andExpect(status().isOk()).andReturn());
        analytics.get("series").forEach(s -> s.get("points").forEach(p ->
                assertThat(p.get("y").isNumber() && p.get("y").asDouble() == 0).as(s.get("key").asText()).isTrue()));
        assertThat(analytics.get("timeByTag").size()).isZero();
        assertThat(analytics.get("periods").size()).isEqualTo(8);
        mvc.perform(get("nostart", "/api/search?q=anything")).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
        mvc.perform(get("nostart", "/api/tags")).andExpect(jsonPath("$.length()").value(0));

        JsonNode team = json(mvc.perform(get("rahul", "/api/manager/recruits")).andExpect(status().isOk()).andReturn());
        JsonNode row = null;
        for (JsonNode r : team) {
            if (r.get("fullName").asText().equals("No Start")) {
                row = r;
            }
        }
        assertThat(row).isNotNull();
        assertThat(row.path("onboardingDay").isNull() || row.path("onboardingDay").isMissingNode()).isTrue();
        assertThat(row.path("startDate").isNull() || row.path("startDate").isMissingNode()).isTrue();
        mvc.perform(get("rahul", "/api/recruits/" + id + "/overview")).andExpect(status().isOk())
                .andExpect(jsonPath("$.lastActivityDate").doesNotExist());
        mvc.perform(get("rahul", "/api/dashboard")).andExpect(status().isOk());

        MvcResult csv = mvc.perform(get("rahul", "/api/reports/recruits/" + id + "?format=csv&from="
                + daysFromToday(-30) + "&to=" + today())).andExpect(status().isOk()).andReturn();
        assertThat(csv.getResponse().getContentAsString()).contains("recruit_username");
        MvcResult pdf = mvc.perform(get("rahul", "/api/reports/recruits/" + id + "?format=pdf&from="
                + daysFromToday(-30) + "&to=" + today())).andExpect(status().isOk()).andReturn();
        assertThat(new String(pdf.getResponse().getContentAsByteArray(), 0, 4)).isEqualTo("%PDF");
    }

    @Test
    void managerWithoutRecruitsGetsEmptyButValidResponses() throws Exception {
        mvc.perform(post("admin", "/api/admin/users", Map.of("fullName", "Lone Manager", "username", "loner",
                "email", "loner@example.com", "role", "MANAGER", "password", "Welcome123")))
                .andExpect(status().isCreated());
        mvc.perform(get("loner", "/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recruitCount").value(0))
                .andExpect(jsonPath("$.needsAttention.length()").value(0));
        mvc.perform(get("loner", "/api/manager/recruits")).andExpect(jsonPath("$.length()").value(0));
        JsonNode team = json(mvc.perform(get("loner", "/api/analytics/team")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recruitCount").value(0)).andReturn());
        team.get("series").forEach(s -> s.get("points").forEach(p -> assertThat(p.get("y").asDouble()).isZero()));
        mvc.perform(get("loner", "/api/search?q=x")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("loner", "/api/tags")).andExpect(jsonPath("$.length()").value(0));
        String range = "&from=" + daysFromToday(-7) + "&to=" + today();
        mvc.perform(get("loner", "/api/reports/team?format=csv" + range)).andExpect(status().isOk());
        MvcResult pdf = mvc.perform(get("loner", "/api/reports/team?format=pdf" + range))
                .andExpect(status().isOk()).andReturn();
        assertThat(new String(pdf.getResponse().getContentAsByteArray(), 0, 4)).isEqualTo("%PDF");
    }

    private MockHttpSession login(String username) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("username", username, "password", "Password123"))))
                .andExpect(status().isOk());
        return session;
    }

    @Test
    void expiredOrUnknownSessionsGet401OnApiAndRedirectOnPages() throws Exception {
        Cookie stale = new Cookie("JSESSIONID", "expired-session-id");
        mvc.perform(MockMvcRequestBuilders.get("/api/dashboard").cookie(stale)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andExpect(header().exists("X-Request-Id"));
        mvc.perform(MockMvcRequestBuilders.get("/recruit/dashboard.html").cookie(stale))
                .andExpect(status().is3xxRedirection()).andExpect(header().string("Location", "/login.html"));
        MockHttpSession invalidated = login("ananya");
        invalidated.invalidate();
        mvc.perform(MockMvcRequestBuilders.post("/api/tasks").session(new MockHttpSession()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutInOneTabEndsThatSessionOnlyAndLaterCallsAre401() throws Exception {
        MockHttpSession tabA = login("ananya");
        MockHttpSession tabB = login("ananya");
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/logout").session(tabA).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(MockMvcRequestBuilders.get("/api/auth/me").session(tabA)).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.post("/api/tasks").session(tabA).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("title", "after logout", "taskDate", today()))))
                .andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.get("/api/auth/me").session(tabB)).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ananya"));
    }

    @Test
    void disabledOrRoleChangedUsersLoseExistingSessions() throws Exception {
        MockHttpSession recruit = login("meera");
        MockHttpSession manager = login("sarah");
        user("meera").setEnabled(false);
        users.flush();
        mvc.perform(MockMvcRequestBuilders.get("/api/dashboard").session(recruit)).andExpect(status().isUnauthorized());
        user("meera").setManager(null);
        user("sarah").setRole(com.codev.onboardingdiary.user.Role.NEW_RECRUIT);
        users.flush();
        mvc.perform(MockMvcRequestBuilders.get("/api/manager/recruits").session(manager))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void missingCsrfOnAuthenticatedSessionIsA403WithTheUniformBody() throws Exception {
        MockHttpSession session = login("ananya");
        mvc.perform(MockMvcRequestBuilders.post("/api/tasks").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Missing or invalid CSRF token"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
    }
}
