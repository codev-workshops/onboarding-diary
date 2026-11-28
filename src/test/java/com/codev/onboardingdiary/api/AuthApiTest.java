package com.codev.onboardingdiary.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.security.LoginThrottle;
import com.codev.onboardingdiary.support.ApiTestBase;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class AuthApiTest extends ApiTestBase {

    @Autowired
    LoginThrottle throttle;

    @BeforeEach
    void resetThrottle() {
        throttle.reset();
    }

    private MockHttpServletRequestBuilder login(String username, String password, String ip) throws Exception {
        return MockMvcRequestBuilders.post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("username", username, "password", password)))
                .with(r -> {
                    r.setRemoteAddr(ip);
                    return r;
                });
    }

    @Test
    void loginWithUsernameOrEmailSucceeds() throws Exception {
        mvc.perform(login("ananya", "Password123", "10.0.0.1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("NEW_RECRUIT"))
                .andExpect(jsonPath("$.manager.fullName").value("Rahul Mehta"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(login("RAHUL@example.com", "Password123", "10.0.0.1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("rahul"));
    }

    @Test
    void wrongPasswordReturnsGeneric401() throws Exception {
        mvc.perform(login("ananya", "nope12345", "10.0.0.1")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/auth/login"));
        mvc.perform(login("ghost", "nope12345", "10.0.0.1")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void disabledAccountCannotLogIn() throws Exception {
        user("meera").setEnabled(false);
        mvc.perform(login("meera", "Password123", "10.0.0.1")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Account is disabled"));
    }

    @Test
    void throttlesUsernameIpPairAfterFiveFailuresButNotOtherIps() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(login("daniel", "wrong-pass1", "10.0.0.9")).andExpect(status().isUnauthorized());
        }
        mvc.perform(login("daniel", "Password123", "10.0.0.9")).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));
        mvc.perform(login("daniel", "Password123", "10.0.0.10")).andExpect(status().isOk());
    }

    @Test
    void throttlesIpAfterManyFailuresAcrossUsernames() throws Exception {
        for (int i = 0; i < 30; i++) {
            mvc.perform(login("user" + i, "wrong-pass1", "10.0.0.20")).andExpect(status().isUnauthorized());
        }
        mvc.perform(login("ananya", "Password123", "10.0.0.20")).andExpect(status().isTooManyRequests());
        mvc.perform(login("ananya", "Password123", "10.0.0.21")).andExpect(status().isOk());
    }

    @Test
    void loginRequiresCsrfToken() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ananya\",\"password\":\"Password123\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Missing or invalid CSRF token"));
    }

    @Test
    void loginValidatesBody() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed JSON request"));
    }

    @Test
    void signupCreatesUnassignedRecruitAndIgnoresRole() throws Exception {
        Map<String, Object> body = Map.of("fullName", "New Person", "username", "New.Person", "email",
                "new@example.com", "password", "Welcome123", "confirmPassword", "Welcome123", "role", "ADMIN");
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.username").value("new.person"))
                .andExpect(jsonPath("$.role").value("NEW_RECRUIT"))
                .andExpect(jsonPath("$.manager").isEmpty());
    }

    @Test
    void signupRejectsDuplicatesAndBadPasswords() throws Exception {
        Map<String, Object> dup = Map.of("fullName", "X", "username", "ANANYA", "email", "x@example.com",
                "password", "Welcome123", "confirmPassword", "Welcome123");
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(dup)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("username"));
        Map<String, Object> weak = Map.of("fullName", "X", "username", "weakling", "email", "w@example.com",
                "password", "short", "confirmPassword", "different");
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(weak)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
    }

    @Test
    void unauthenticatedApiReturns401JsonAndPagesRedirect() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));
        mvc.perform(MockMvcRequestBuilders.get("/recruit/dashboard.html")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/login.html")));
        mvc.perform(MockMvcRequestBuilders.get("/login.html")).andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("default-src 'self'")))
                .andExpect(header().string("X-Frame-Options", "DENY"));
    }

    @Test
    void configAndCsrfEndpointsArePublic() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/auth/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.signupEnabled").value(true))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.demoAccounts.length()").value(6));
        mvc.perform(MockMvcRequestBuilders.get("/api/auth/csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").isNotEmpty())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void homeRedirectsByRole() throws Exception {
        mvc.perform(get("ananya", "/")).andExpect(header().string("Location", "/recruit/dashboard.html"));
        mvc.perform(get("rahul", "/")).andExpect(header().string("Location", "/manager/dashboard.html"));
        mvc.perform(get("admin", "/")).andExpect(header().string("Location", "/admin/dashboard.html"));
        mvc.perform(MockMvcRequestBuilders.get("/")).andExpect(header().string("Location", "/login.html"));
    }

    @Test
    void rolePagesAreProtected() throws Exception {
        mvc.perform(get("ananya", "/admin/users.html")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/"));
        mvc.perform(get("ananya", "/api/admin/users")).andExpect(status().isForbidden());
        mvc.perform(get("admin", "/admin/users.html")).andExpect(status().isOk());
    }

    @Test
    void sessionEndsWhenUserIsDisabled() throws Exception {
        var builder = get("meera", "/api/auth/me");
        user("meera").setEnabled(false);
        mvc.perform(builder).andExpect(status().isUnauthorized());
    }

    @Test
    void profileUpdateAndPasswordChange() throws Exception {
        mvc.perform(put("ananya", "/api/profile", Map.of("fullName", "Ananya I.", "email", "Ananya2@Example.com",
                        "jobTitle", "SWE I", "department", "Eng")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ananya2@example.com"));
        mvc.perform(put("ananya", "/api/profile", Map.of("fullName", "A", "email", "rahul@example.com")))
                .andExpect(status().isConflict());
        mvc.perform(put("ananya", "/api/profile/password", Map.of("currentPassword", "wrong",
                        "newPassword", "Another123", "confirmPassword", "Another123")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("currentPassword"));
        mvc.perform(put("ananya", "/api/profile/password", Map.of("currentPassword", "Password123",
                        "newPassword", "Another123", "confirmPassword", "Another123")))
                .andExpect(status().isNoContent());
    }
}
