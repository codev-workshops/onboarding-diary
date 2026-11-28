package com.codev.onboardingdiary.api;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import com.codev.onboardingdiary.support.ApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class SecurityHeadersTest extends ApiTestBase {

    private static void assertSecurityHeaders(ResultActions result) throws Exception {
        result.andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", containsString("camera=()")))
                .andExpect(header().string("Cross-Origin-Opener-Policy", "same-origin"))
                .andExpect(header().exists("X-Request-Id"));
    }

    private static void assertNoStore(ResultActions result) throws Exception {
        result.andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void apiResponsesCarryAllSecurityHeadersAndNoStore() throws Exception {
        for (ResultActions r : new ResultActions[] {
                mvc.perform(MockMvcRequestBuilders.get("/api/auth/config")),
                mvc.perform(get("ananya", "/api/dashboard")),
                mvc.perform(get("rahul", "/api/search?q=x")),
                mvc.perform(get("admin", "/api/analytics/team")),
                mvc.perform(MockMvcRequestBuilders.get("/api/auth/me")),
                mvc.perform(get("ananya", "/api/admin/users")),
                mvc.perform(get("ananya", "/api/tasks/999999")),
                mvc.perform(get("rahul", "/api/reports/team?from=" + daysFromToday(-7) + "&to=" + today()
                        + "&format=csv"))}) {
            assertSecurityHeaders(r);
            assertNoStore(r);
        }
    }

    @Test
    void pagesAndActuatorCarrySecurityHeaders() throws Exception {
        assertSecurityHeaders(mvc.perform(MockMvcRequestBuilders.get("/login.html")));
        assertSecurityHeaders(mvc.perform(get("ananya", "/recruit/dashboard.html")));
        assertSecurityHeaders(mvc.perform(MockMvcRequestBuilders.get("/actuator/health")));
        assertNoStore(mvc.perform(MockMvcRequestBuilders.get("/actuator/health")));
    }
}
