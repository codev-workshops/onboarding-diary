package com.codev.diary.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Helpers to obtain real tokens through the auth endpoints. */
public final class AuthTestSupport {

    public static final String DEV_PASSWORD = "Password123";
    public static final String ADMIN = "admin@onboarding.local";
    public static final String MANAGER = "manager@onboarding.local";
    public static final String RECRUIT = "recruit@onboarding.local";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private AuthTestSupport() {}

    public static String json(Object value) {
        return JSON.writeValueAsString(value);
    }

    public static JsonNode read(String body) {
        return JSON.readTree(body);
    }

    public static JsonNode login(MockMvc mockMvc, String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body);
    }

    public static String accessToken(MockMvc mockMvc, String email) throws Exception {
        return login(mockMvc, email, DEV_PASSWORD).get("accessToken").asString();
    }

    public static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.test";
    }

    public static JsonNode signup(MockMvc mockMvc, String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", password, "fullName", "Test User"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body);
    }

    public static String bearer(String token) {
        return "Bearer " + token;
    }
}
