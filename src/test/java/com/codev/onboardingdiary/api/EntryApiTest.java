package com.codev.onboardingdiary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.support.ApiTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EntryApiTest extends ApiTestBase {

    private Map<String, Object> task(String title) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("taskDate", today());
        return body;
    }

    @Test
    void taskLifecycle() throws Exception {
        Map<String, Object> body = task("  Learn the build  ");
        body.put("tags", List.of("Java", "java", "build-tools"));
        body.put("timeSpentMinutes", 30);
        JsonNode created = json(mvc.perform(post("ananya", "/api/tasks", body))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.title").value("Learn the build"))
                .andExpect(jsonPath("$.status").value("PLANNED"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andReturn());
        long id = created.get("id").asLong();

        body.put("status", "COMPLETED");
        body.put("version", created.get("version").asInt());
        JsonNode updated = json(mvc.perform(put("ananya", "/api/tasks/" + id, body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.completedAt").isNotEmpty()).andReturn());

        body.put("version", created.get("version").asInt());
        mvc.perform(put("ananya", "/api/tasks/" + id, body)).andExpect(status().isConflict());

        body.put("status", "IN_PROGRESS");
        body.put("version", updated.get("version").asInt());
        mvc.perform(put("ananya", "/api/tasks/" + id, body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.completedAt").isEmpty());

        mvc.perform(get("ananya", "/api/tasks?tag=build-tools")).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("ananya", "/api/tasks?q=LEARN")).andExpect(jsonPath("$.content[0].id").value(id));
        mvc.perform(delete("ananya", "/api/tasks/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("ananya", "/api/tasks/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void taskValidation() throws Exception {
        Map<String, Object> body = task(" ");
        body.put("taskDate", daysFromToday(31));
        body.put("timeSpentMinutes", 2000);
        mvc.perform(post("ananya", "/api/tasks", body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='title')]").exists())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='timeSpentMinutes')]").exists());
        Map<String, Object> future = task("Plan");
        future.put("taskDate", daysFromToday(31));
        mvc.perform(post("ananya", "/api/tasks", future)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("taskDate"));
        future.put("taskDate", daysFromToday(30));
        mvc.perform(post("ananya", "/api/tasks", future)).andExpect(status().isCreated());
        Map<String, Object> badEnum = task("x");
        badEnum.put("status", "DONE");
        mvc.perform(post("ananya", "/api/tasks", badEnum)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("status"));
        Map<String, Object> badDate = task("x");
        badDate.put("taskDate", "28-11-2026");
        mvc.perform(post("ananya", "/api/tasks", badDate)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("taskDate"));
        Map<String, Object> badTags = task("x");
        badTags.put("tags", List.of("no spaces allowed"));
        mvc.perform(post("ananya", "/api/tasks", badTags)).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/tasks?size=500")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/tasks?sort=password")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/tasks?from=2026-02-01&to=2026-01-01")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/tasks?status=NOPE")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", "/api/tasks?sort=title,asc")).andExpect(status().isOk());
    }

    @Test
    void issueRules() throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", "VPN drops", "issueDate", today(),
                "category", "ENVIRONMENT", "severity", "HIGH"));
        Map<String, Object> resolvedOnCreate = new HashMap<>(body);
        resolvedOnCreate.put("status", "RESOLVED");
        resolvedOnCreate.put("resolution", "fixed");
        mvc.perform(post("ananya", "/api/issues", resolvedOnCreate)).andExpect(status().isBadRequest());
        Map<String, Object> future = new HashMap<>(body);
        future.put("issueDate", daysFromToday(1));
        mvc.perform(post("ananya", "/api/issues", future)).andExpect(status().isBadRequest());

        JsonNode created = json(mvc.perform(post("ananya", "/api/issues", body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN")).andReturn());
        long id = created.get("id").asLong();
        body.put("status", "RESOLVED");
        body.put("version", 0);
        mvc.perform(put("ananya", "/api/issues/" + id, body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("resolution"));
        body.put("resolution", "Restarted router");
        mvc.perform(put("ananya", "/api/issues/" + id, body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());
        body.put("status", "OPEN");
        body.remove("resolution");
        body.put("version", 1);
        mvc.perform(put("ananya", "/api/issues/" + id, body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.resolvedAt").isEmpty())
                .andExpect(jsonPath("$.resolution").value("Restarted router"));

        JsonNode openFirst = json(mvc.perform(get("ananya", "/api/issues?size=50")).andReturn());
        assertThat(openFirst.at("/content/" + (openFirst.get("content").size() - 1) + "/status").asText())
                .isEqualTo("RESOLVED");
        mvc.perform(get("ananya", "/api/issues?openFirst=false&sort=issueDate,asc")).andExpect(status().isOk());
        mvc.perform(get("ananya", "/api/issues?severity=HIGH&category=ENVIRONMENT"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void feedbackByRecruitAndManager() throws Exception {
        mvc.perform(post("ananya", "/api/feedback", Map.of("feedbackDate", today(), "content", "x")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("source"));
        mvc.perform(post("ananya", "/api/feedback", Map.of("feedbackDate", today(), "source", "PEER",
                        "givenBy", "Sam", "sentiment", "POSITIVE", "content", "Nice work")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.editable").value(true));
        JsonNode note = json(mvc.perform(post("rahul", "/api/feedback", Map.of("recruitId", id("ananya"),
                        "feedbackDate", today(), "source", "PEER", "content", "Great demo")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("MANAGER"))
                .andExpect(jsonPath("$.author.fullName").value("Rahul Mehta")).andReturn());
        mvc.perform(get("ananya", "/api/feedback?authorId={id}", id("rahul")))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("rahul", "/api/feedback?recruitId={r}&sentiment=NEUTRAL&source=MANAGER", id("ananya")))
                .andExpect(status().isOk());
        mvc.perform(delete("rahul", "/api/feedback/{id}", note.get("id").asLong())).andExpect(status().isNoContent());
    }

    @Test
    void notesPinnedFirst() throws Exception {
        JsonNode created = json(mvc.perform(post("ananya", "/api/notes", Map.of("title", "Wifi", "content",
                "Guest: x", "noteDate", today()))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.pinned").value(false)).andReturn());
        JsonNode page = json(mvc.perform(get("ananya", "/api/notes")).andReturn());
        assertThat(page.at("/content/0/pinned").asBoolean()).isTrue();
        mvc.perform(get("ananya", "/api/notes?pinned=true")).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(put("ananya", "/api/notes/" + created.get("id").asLong(), Map.of("title", "Wifi", "content",
                "Guest: y", "noteDate", today(), "pinned", true, "version", 0))).andExpect(status().isOk());
        mvc.perform(get("ananya", "/api/notes?pinned=true&q=guest")).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(post("ananya", "/api/notes", Map.of("title", "x", "noteDate", today())))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("ananya", "/api/notes/{id}", created.get("id").asLong())).andExpect(status().isNoContent());
    }
}
