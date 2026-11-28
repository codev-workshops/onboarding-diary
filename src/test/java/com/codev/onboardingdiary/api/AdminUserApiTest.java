package com.codev.onboardingdiary.api;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.support.ApiTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AdminUserApiTest extends ApiTestBase {

    private Map<String, Object> newUser(String username, String role) {
        Map<String, Object> body = new HashMap<>(Map.of("fullName", "Test " + username, "username", username,
                "email", username + "@example.com", "role", role, "password", "Welcome123"));
        return body;
    }

    private Map<String, Object> updateOf(JsonNode u) {
        Map<String, Object> body = new HashMap<>();
        body.put("fullName", u.get("fullName").asText());
        body.put("username", u.get("username").asText());
        body.put("email", u.get("email").asText());
        body.put("role", u.get("role").asText());
        body.put("version", u.get("version").asInt());
        if (!u.get("manager").isNull()) {
            body.put("managerId", u.at("/manager/id").asLong());
        }
        return body;
    }

    @Test
    void listAndFilterUsers() throws Exception {
        mvc.perform(get("admin", "/api/admin/users")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(6));
        mvc.perform(get("admin", "/api/admin/users?role=MANAGER")).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("admin", "/api/admin/users?q=nair")).andExpect(jsonPath("$.content[0].username").value("meera"));
        mvc.perform(get("admin", "/api/admin/users?unassigned=true")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("admin", "/api/admin/users?enabled=false&sort=username,desc")).andExpect(status().isOk());
        mvc.perform(get("admin", "/api/admin/users/{id}", 99999)).andExpect(status().isNotFound());
        mvc.perform(get("admin", "/api/admin/managers")).andExpect(jsonPath("$[0].recruitCount").value(2));
    }

    @Test
    void createUserRules() throws Exception {
        Map<String, Object> recruit = newUser("zoe", "NEW_RECRUIT");
        recruit.put("managerId", id("sarah"));
        mvc.perform(post("admin", "/api/admin/users", recruit)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.manager.fullName").value("Sarah Collins"));
        mvc.perform(post("admin", "/api/admin/users", newUser("ZOE", "MANAGER"))).andExpect(status().isConflict());
        Map<String, Object> badManager = newUser("yan", "MANAGER");
        badManager.put("managerId", id("sarah"));
        mvc.perform(post("admin", "/api/admin/users", badManager)).andExpect(status().isBadRequest());
        Map<String, Object> notAManager = newUser("yan", "NEW_RECRUIT");
        notAManager.put("managerId", id("ananya"));
        mvc.perform(post("admin", "/api/admin/users", notAManager)).andExpect(status().isBadRequest());
        Map<String, Object> weak = newUser("yan", "ADMIN");
        weak.put("password", "yan");
        mvc.perform(post("admin", "/api/admin/users", weak)).andExpect(status().isBadRequest());
        Map<String, Object> badRole = newUser("yan", "SUPERUSER");
        mvc.perform(post("admin", "/api/admin/users", badRole)).andExpect(status().isBadRequest());
    }

    @Test
    void managerWithRecruitsCannotBeDemotedDisabledOrDeleted() throws Exception {
        JsonNode rahul = json(mvc.perform(get("admin", "/api/admin/users/{id}", id("rahul"))).andReturn());
        Map<String, Object> demote = updateOf(rahul);
        demote.put("role", "NEW_RECRUIT");
        mvc.perform(put("admin", "/api/admin/users/" + id("rahul"), demote)).andExpect(status().isConflict());
        mvc.perform(put("admin", "/api/admin/users/" + id("rahul") + "/status", Map.of("enabled", false)))
                .andExpect(status().isConflict());
        mvc.perform(delete("admin", "/api/admin/users/{id}", id("rahul"))).andExpect(status().isConflict());
    }

    @Test
    void recruitRoleChangeClearsManagerAndStaleVersionConflicts() throws Exception {
        JsonNode meera = json(mvc.perform(get("admin", "/api/admin/users/{id}", id("meera"))).andReturn());
        Map<String, Object> promote = updateOf(meera);
        promote.put("role", "MANAGER");
        promote.remove("managerId");
        mvc.perform(put("admin", "/api/admin/users/" + id("meera"), promote)).andExpect(status().isOk())
                .andExpect(jsonPath("$.manager").isEmpty())
                .andExpect(jsonPath("$.role").value("MANAGER"));
        mvc.perform(put("admin", "/api/admin/users/" + id("meera"), promote)).andExpect(status().isConflict());
        mvc.perform(put("admin", "/api/admin/users/" + id("meera") + "/manager", Map.of("managerId", id("rahul"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminSelfProtection() throws Exception {
        JsonNode admin = json(mvc.perform(get("admin", "/api/admin/users/{id}", id("admin"))).andReturn());
        Map<String, Object> demote = updateOf(admin);
        demote.put("role", "MANAGER");
        mvc.perform(put("admin", "/api/admin/users/" + id("admin"), demote)).andExpect(status().isBadRequest());
        mvc.perform(put("admin", "/api/admin/users/" + id("admin") + "/status", Map.of("enabled", false)))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("admin", "/api/admin/users/{id}", id("admin"))).andExpect(status().isBadRequest());
    }

    @Test
    void assignDisableResetAndDelete() throws Exception {
        long zoe = json(mvc.perform(post("admin", "/api/admin/users", newUser("zoe", "NEW_RECRUIT"))).andReturn())
                .get("id").asLong();
        mvc.perform(get("admin", "/api/admin/users?unassigned=true")).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(put("admin", "/api/admin/users/" + zoe + "/manager", Map.of("managerId", id("rahul"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.manager.fullName").value("Rahul Mehta"));
        Map<String, Object> unassign = new HashMap<>();
        unassign.put("managerId", null);
        mvc.perform(put("admin", "/api/admin/users/" + zoe + "/manager", unassign))
                .andExpect(status().isOk()).andExpect(jsonPath("$.manager").isEmpty());
        mvc.perform(put("admin", "/api/admin/users/" + zoe + "/status", Map.of("enabled", false)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(put("admin", "/api/admin/users/" + zoe + "/password", Map.of("newPassword", "short")))
                .andExpect(status().isBadRequest());
        mvc.perform(put("admin", "/api/admin/users/" + zoe + "/password", Map.of("newPassword", "Reset12345")))
                .andExpect(status().isNoContent());
        mvc.perform(delete("admin", "/api/admin/users/{id}", zoe)).andExpect(status().isNoContent());
        mvc.perform(delete("admin", "/api/admin/users/{id}", id("ananya"))).andExpect(status().isConflict());
    }
}
