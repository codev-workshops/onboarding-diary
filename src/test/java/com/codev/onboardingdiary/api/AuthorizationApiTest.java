package com.codev.onboardingdiary.api;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.support.ApiTestBase;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Role, ownership and manager-assignment rules (REQUIREMENTS.md §4.3-4.4). */
class AuthorizationApiTest extends ApiTestBase {

    private long firstTaskOf(String username) throws Exception {
        return json(mvc.perform(get(username, "/api/tasks?size=1")).andReturn()).at("/content/0/id").asLong();
    }

    private long managerFeedbackOf(String recruit) throws Exception {
        var page = json(mvc.perform(get(recruit, "/api/feedback?source=MANAGER")).andReturn());
        return page.at("/content/0/id").asLong();
    }

    @Test
    void recruitOnlySeesOwnRecords() throws Exception {
        long danielTask = firstTaskOf("daniel");
        mvc.perform(get("ananya", "/api/tasks/{id}", danielTask)).andExpect(status().isForbidden());
        mvc.perform(get("ananya", "/api/tasks?recruitId={id}", id("daniel"))).andExpect(status().isForbidden());
        mvc.perform(put("ananya", "/api/tasks/" + danielTask, Map.of("title", "x", "taskDate", today())))
                .andExpect(status().isForbidden());
        mvc.perform(delete("ananya", "/api/tasks/{id}", danielTask)).andExpect(status().isForbidden());
        mvc.perform(get("ananya", "/api/tasks/{id}", 999999)).andExpect(status().isNotFound());
    }

    @Test
    void managerReadsOnlyAssignedRecruits() throws Exception {
        mvc.perform(get("rahul", "/api/tasks?recruitId={id}", id("ananya"))).andExpect(status().isOk());
        mvc.perform(get("rahul", "/api/issues?recruitId={id}", id("daniel"))).andExpect(status().isOk());
        mvc.perform(get("rahul", "/api/notes?recruitId={id}", id("meera"))).andExpect(status().isForbidden());
        mvc.perform(get("sarah", "/api/tasks/{id}", firstTaskOf("ananya"))).andExpect(status().isForbidden());
        mvc.perform(get("rahul", "/api/tasks")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("recruitId"));
        mvc.perform(get("rahul", "/api/tasks?recruitId={id}", 999999)).andExpect(status().isNotFound());
        mvc.perform(get("rahul", "/api/recruits/{id}/overview", id("meera"))).andExpect(status().isForbidden());
    }

    @Test
    void managerAndAdminCannotWriteRecruitEntries() throws Exception {
        Map<String, Object> task = Map.of("title", "x", "taskDate", today());
        mvc.perform(post("rahul", "/api/tasks", task)).andExpect(status().isForbidden());
        mvc.perform(post("admin", "/api/issues", Map.of("title", "x", "issueDate", today(), "category", "ACCESS")))
                .andExpect(status().isForbidden());
        long ananyaTask = firstTaskOf("ananya");
        mvc.perform(put("rahul", "/api/tasks/" + ananyaTask, task)).andExpect(status().isForbidden());
        mvc.perform(delete("admin", "/api/tasks/{id}", ananyaTask)).andExpect(status().isForbidden());
    }

    @Test
    void adminReadsEverything() throws Exception {
        mvc.perform(get("admin", "/api/tasks?recruitId={id}", id("meera"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(11));
        mvc.perform(get("admin", "/api/recruits/{id}/overview", id("daniel"))).andExpect(status().isOk());
        mvc.perform(get("admin", "/api/tasks?recruitId={id}", id("rahul"))).andExpect(status().isNotFound());
    }

    @Test
    void roleProtectedEndpoints() throws Exception {
        mvc.perform(get("ananya", "/api/admin/users")).andExpect(status().isForbidden());
        mvc.perform(get("rahul", "/api/admin/users")).andExpect(status().isForbidden());
        mvc.perform(get("ananya", "/api/manager/recruits")).andExpect(status().isForbidden());
        mvc.perform(get("admin", "/api/manager/recruits")).andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get("/api/tasks")).andExpect(status().isUnauthorized());
    }

    @Test
    void feedbackAuthorshipRules() throws Exception {
        long managerNote = managerFeedbackOf("ananya");
        Map<String, Object> edit = Map.of("feedbackDate", today(), "source", "PEER", "sentiment", "NEUTRAL",
                "content", "edited");
        mvc.perform(put("ananya", "/api/feedback/" + managerNote, edit)).andExpect(status().isForbidden());
        mvc.perform(delete("ananya", "/api/feedback/{id}", managerNote)).andExpect(status().isForbidden());
        mvc.perform(get("ananya", "/api/feedback/{id}", managerNote)).andExpect(status().isOk())
                .andExpect(jsonPath("$.editable").value(false))
                .andExpect(jsonPath("$.author.role").value("MANAGER"));
        mvc.perform(put("rahul", "/api/feedback/" + managerNote, edit)).andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("MANAGER"))
                .andExpect(jsonPath("$.content").value("edited"));

        long recruitNote = json(mvc.perform(get("ananya", "/api/feedback?source=PEER")).andReturn())
                .at("/content/0/id").asLong();
        mvc.perform(put("rahul", "/api/feedback/" + recruitNote, edit)).andExpect(status().isForbidden());
        mvc.perform(delete("admin", "/api/feedback/{id}", recruitNote)).andExpect(status().isForbidden());

        mvc.perform(post("rahul", "/api/feedback", Map.of("recruitId", id("meera"), "feedbackDate", today(),
                "content", "hi"))).andExpect(status().isForbidden());
        mvc.perform(post("admin", "/api/feedback", Map.of("recruitId", id("meera"), "feedbackDate", today(),
                "content", "hi"))).andExpect(status().isForbidden());
        mvc.perform(post("rahul", "/api/feedback", Map.of("feedbackDate", today(), "content", "hi")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reassignmentMovesAccessImmediately() throws Exception {
        long managerNote = managerFeedbackOf("ananya");
        mvc.perform(put("admin", "/api/admin/users/" + id("ananya") + "/manager", Map.of("managerId", id("sarah"))))
                .andExpect(status().isOk());
        mvc.perform(get("rahul", "/api/tasks?recruitId={id}", id("ananya"))).andExpect(status().isForbidden());
        mvc.perform(get("sarah", "/api/tasks?recruitId={id}", id("ananya"))).andExpect(status().isOk());
        mvc.perform(delete("rahul", "/api/feedback/{id}", managerNote)).andExpect(status().isForbidden());
        mvc.perform(get("sarah", "/api/feedback/{id}", managerNote)).andExpect(status().isOk())
                .andExpect(jsonPath("$.author.fullName").value("Rahul Mehta"));
    }
}
