package com.codev.onboardingdiary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.support.ApiTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class SearchAnalyticsApiTest extends ApiTestBase {

    @Test
    void recruitSearchIsScopedToOwnDiaryAndHighlightsAcrossTypes() throws Exception {
        JsonNode res = json(mvc.perform(get("ananya", "/api/search?q=PAYMENTS")).andExpect(status().isOk())
                .andExpect(jsonPath("$.results[*].recruitId", everyItem(is(id("ananya").intValue()))))
                .andExpect(jsonPath("$.total", greaterThanOrEqualTo(3)))
                .andReturn());
        assertThat(res.get("countsByType").has("TASK")).isTrue();
        assertThat(res.get("countsByType").has("ISSUE")).isTrue();
        mvc.perform(get("ananya", "/api/search?q=payments&types=issue"))
                .andExpect(jsonPath("$.results[*].type", everyItem(is("ISSUE"))));
        mvc.perform(get("ananya", "/api/search?q=payments&size=1&page=1"))
                .andExpect(jsonPath("$.results.length()").value(1))
                .andExpect(jsonPath("$.page").value(1));
    }

    @Test
    void feedbackAndNotesAreSearchable() throws Exception {
        mvc.perform(post("ananya", "/api/notes", Map.of("title", "Zebra checklist", "content", "Ask about 100%_coverage",
                "noteDate", today(), "tags", java.util.List.of("zebra")))).andExpect(status().isCreated());
        mvc.perform(get("ananya", "/api/search?q=100%_cov")).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.results[0].type").value("NOTE"))
                .andExpect(jsonPath("$.results[0].tags[0]").value("zebra"));
        mvc.perform(get("ananya", "/api/search?q=10__")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("ananya", "/api/search?types=FEEDBACK"))
                .andExpect(jsonPath("$.results[0].title").value(org.hamcrest.Matchers.startsWith("Feedback · ")));
    }

    @Test
    void statusFilterNarrowsResults() throws Exception {
        long tasks = json(mvc.perform(get("rahul", "/api/search?types=TASK")).andReturn()).get("total").asLong();
        long completed = json(mvc.perform(get("rahul", "/api/search?types=TASK&status=completed"))
                .andExpect(jsonPath("$.results[*].status", everyItem(is("COMPLETED"))))
                .andReturn()).get("total").asLong();
        assertThat(completed).isPositive().isLessThan(tasks);
    }

    @Test
    void tagFilteringSupportsAllAndAny() throws Exception {
        long all = json(mvc.perform(get("ananya", "/api/search?tags=k8s,access")).andReturn()).get("total").asLong();
        long any = json(mvc.perform(get("ananya", "/api/search?tags=k8s&tags=payments&match=any")).andReturn())
                .get("total").asLong();
        long payments = json(mvc.perform(get("ananya", "/api/search?tags=PAYMENTS")).andReturn()).get("total").asLong();
        assertThat(all).isEqualTo(1);
        assertThat(any).isEqualTo(payments + 1);
        mvc.perform(get("ananya", "/api/search?tags=pay")).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void managerAndAdminScopes() throws Exception {
        mvc.perform(get("rahul", "/api/search?tags=access"))
                .andExpect(jsonPath("$.results[*].recruitName", hasItem("Ananya Iyer")))
                .andExpect(jsonPath("$.results[*].recruitName", hasItem("Daniel Brooks")))
                .andExpect(jsonPath("$.results[*].recruitId", not(hasItem(id("meera").intValue()))));
        mvc.perform(get("rahul", "/api/search?recruitId={id}&tags=access", id("daniel")))
                .andExpect(jsonPath("$.results[*].recruitId", everyItem(is(id("daniel").intValue()))));
        mvc.perform(get("sarah", "/api/search?q=payments"))
                .andExpect(jsonPath("$.results[*].recruitId", everyItem(is(id("meera").intValue()))));
        long rahulTotal = json(mvc.perform(get("rahul", "/api/search")).andReturn()).get("total").asLong();
        long adminTotal = json(mvc.perform(get("admin", "/api/search")).andReturn()).get("total").asLong();
        assertThat(adminTotal).isGreaterThan(rahulTotal);
    }

    @Test
    void searchAuthorizationAndValidation() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/search")).andExpect(status().isUnauthorized());
        mvc.perform(get("ananya", "/api/search?recruitId={id}", id("daniel"))).andExpect(status().isForbidden());
        mvc.perform(get("rahul", "/api/search?recruitId={id}", id("meera"))).andExpect(status().isForbidden());
        mvc.perform(get("rahul", "/api/search?recruitId={id}", id("sarah"))).andExpect(status().isNotFound());
        mvc.perform(get("admin", "/api/search?recruitId=999999")).andExpect(status().isNotFound());
        mvc.perform(get("ananya", "/api/search?types=TASK,BOGUS")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("types"));
        mvc.perform(get("ananya", "/api/search?match=some")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/search?status=x;drop")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/search?tags=Bad Tag!")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/search?q=" + "x".repeat(101))).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/search?size=0")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/search?page=-1")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/search?from=" + today() + "&to=" + daysFromToday(-1)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tagCloudIsScoped() throws Exception {
        mvc.perform(get("ananya", "/api/tags")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.tag == 'payments')].count", hasItem(greaterThanOrEqualTo(3))));
        mvc.perform(get("sarah", "/api/tags")).andExpect(jsonPath("$[*].tag", not(hasItem("k8s"))));
        mvc.perform(get("ananya", "/api/tags?recruitId={id}", id("meera"))).andExpect(status().isForbidden());
    }

    @Test
    void recruitAnalyticsDefaultsToEightWeeks() throws Exception {
        JsonNode a = json(mvc.perform(get("ananya", "/api/analytics/recruits/{id}", id("ananya")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granularity").value("WEEK"))
                .andExpect(jsonPath("$.recruitCount").value(1))
                .andExpect(jsonPath("$.periods.length()").value(8))
                .andExpect(jsonPath("$.periods[7].end").value(today()))
                .andReturn());
        assertThat(sum(a, "tasksCompleted")).isPositive();
        assertThat(sum(a, "tasksLogged")).isGreaterThanOrEqualTo(sum(a, "tasksCompleted"));
        assertThat(sum(a, "issuesOpened")).isEqualTo(3);
        assertThat(sum(a, "issuesResolved")).isPositive();
        assertThat(a.get("timeByTag").size()).isPositive();
        mvc.perform(get("ananya", "/api/analytics/recruits/{id}?from={f}&to={t}&granularity=day", id("ananya"),
                daysFromToday(-6), today())).andExpect(jsonPath("$.periods.length()").value(7))
                .andExpect(jsonPath("$.periods[0].x").value(daysFromToday(-6)));
    }

    @Test
    void teamAnalyticsScopes() throws Exception {
        mvc.perform(get("rahul", "/api/analytics/team")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recruitCount").value(2));
        mvc.perform(get("admin", "/api/analytics/team")).andExpect(jsonPath("$.recruitCount").value(3));
        JsonNode rahul = json(mvc.perform(get("rahul", "/api/analytics/team")).andReturn());
        JsonNode admin = json(mvc.perform(get("admin", "/api/analytics/team")).andReturn());
        assertThat(sum(admin, "tasksLogged")).isGreaterThan(sum(rahul, "tasksLogged"));
        mvc.perform(get("rahul", "/api/analytics/recruits/{id}", id("daniel"))).andExpect(status().isOk());
    }

    @Test
    void analyticsAuthorizationAndValidation() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/analytics/team")).andExpect(status().isUnauthorized());
        mvc.perform(get("ananya", "/api/analytics/team")).andExpect(status().isForbidden());
        mvc.perform(get("ananya", "/api/analytics/recruits/{id}", id("daniel"))).andExpect(status().isForbidden());
        mvc.perform(get("rahul", "/api/analytics/recruits/{id}", id("meera"))).andExpect(status().isForbidden());
        mvc.perform(get("admin", "/api/analytics/recruits/{id}", id("rahul"))).andExpect(status().isNotFound());
        mvc.perform(get("admin", "/api/analytics/team?granularity=month")).andExpect(status().isBadRequest());
        mvc.perform(get("admin", "/api/analytics/team?from={f}&granularity=day", daysFromToday(-120)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("admin", "/api/analytics/team?from={f}", daysFromToday(-400))).andExpect(status().isBadRequest());
        mvc.perform(get("admin", "/api/analytics/team?from={f}&to={t}", today(), daysFromToday(-3)))
                .andExpect(status().isBadRequest());
    }

    private static double sum(JsonNode analytics, String key) {
        for (JsonNode s : analytics.get("series")) {
            if (s.get("key").asText().equals(key)) {
                double total = 0;
                for (JsonNode p : s.get("points")) {
                    total += p.get("y").asDouble();
                }
                return total;
            }
        }
        throw new AssertionError("missing series " + key);
    }
}
