package com.codev.onboardingdiary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.support.ApiTestBase;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

class DashboardReportApiTest extends ApiTestBase {

    @Test
    void dashboardsPerRole() throws Exception {
        mvc.perform(get("ananya", "/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("RECRUIT"))
                .andExpect(jsonPath("$.onboardingDay").value(19))
                .andExpect(jsonPath("$.manager.fullName").value("Rahul Mehta"))
                .andExpect(jsonPath("$.recentActivity.length()").value(10));
        mvc.perform(get("rahul", "/api/dashboard")).andExpect(jsonPath("$.type").value("MANAGER"))
                .andExpect(jsonPath("$.recruitCount").value(2))
                .andExpect(jsonPath("$.needsAttention[0].fullName").value("Daniel Brooks"));
        mvc.perform(get("admin", "/api/dashboard")).andExpect(jsonPath("$.type").value("ADMIN"))
                .andExpect(jsonPath("$.usersByRole.NEW_RECRUIT").value(3))
                .andExpect(jsonPath("$.managerLoad.length()").value(2));
    }

    @Test
    void managerTeamAndOverview() throws Exception {
        mvc.perform(get("rahul", "/api/manager/recruits")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fullName").value("Daniel Brooks"))
                .andExpect(jsonPath("$[0].openHighOrCriticalIssues").value(1));
        mvc.perform(get("rahul", "/api/manager/recruits?sort=fullName,asc"))
                .andExpect(jsonPath("$[0].fullName").value("Ananya Iyer"));
        mvc.perform(get("rahul", "/api/manager/recruits?sort=bogus")).andExpect(status().isBadRequest());
        mvc.perform(get("sarah", "/api/manager/recruits/{id}", id("meera"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.tasksByStatus.COMPLETED").value(9));
    }

    private MvcResult report(String who, String url) throws Exception {
        return mvc.perform(get(who, url)).andReturn();
    }

    @Test
    void recruitCsvReportIsSafeAndComplete() throws Exception {
        mvc.perform(post("ananya", "/api/notes", Map.of("title", "=HYPERLINK(\"http://x\")", "content", "+cmd",
                "noteDate", today()))).andExpect(status().isCreated());
        MvcResult r = report("ananya", "/api/reports/recruits/" + id("ananya") + "?from=" + daysFromToday(-60)
                + "&to=" + today() + "&format=CSV");
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getContentType()).startsWith("text/csv");
        assertThat(r.getResponse().getHeader("Content-Disposition"))
                .contains("onboarding-diary_ananya_" + daysFromToday(-60) + "_" + today() + ".csv");
        String csv = new String(r.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFFrecruit_username,recruit_name,record_type");
        assertThat(csv).contains("'=HYPERLINK").contains("'+cmd").contains(",TASK,").contains(",ISSUE,")
                .contains(",FEEDBACK,").contains(",NOTE,");
    }

    @Test
    void sectionsFilterAndEmptyRange() throws Exception {
        String csv = report("rahul", "/api/reports/recruits/" + id("ananya") + "?from=" + daysFromToday(-60)
                + "&to=" + today() + "&format=csv&sections=issues").getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains(",ISSUE,").doesNotContain(",TASK,");
        String empty = report("ananya", "/api/reports/recruits/" + id("ananya")
                + "?from=2020-01-01&to=2020-01-31&format=csv").getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(empty.trim().lines()).hasSize(1);
    }

    @Test
    void pdfReports() throws Exception {
        MvcResult r = report("rahul", "/api/reports/recruits/" + id("daniel") + "?from=" + daysFromToday(-30)
                + "&to=" + today() + "&format=pdf");
        assertThat(r.getResponse().getContentType()).isEqualTo("application/pdf");
        assertThat(new String(r.getResponse().getContentAsByteArray(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
        MvcResult team = report("rahul", "/api/reports/team?from=" + daysFromToday(-30) + "&to=" + today()
                + "&format=pdf");
        assertThat(team.getResponse().getStatus()).isEqualTo(200);
        assertThat(team.getResponse().getHeader("Content-Disposition")).contains("team-report_rahul_");
        MvcResult empty = report("ananya", "/api/reports/recruits/" + id("ananya") + "?from=2020-01-01&to=2020-01-02&format=pdf");
        assertThat(new String(empty.getResponse().getContentAsByteArray(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void pdfEmbedsUnicodeFontsForNonLatinText() throws Exception {
        mvc.perform(post("ananya", "/api/notes", Map.of("title", "हिंदी नोट्स", "content", "किताब पढ़ी — Ünïcödé",
                "noteDate", today()))).andExpect(status().isCreated());
        byte[] pdf = report("ananya", "/api/reports/recruits/" + id("ananya") + "?from=" + today() + "&to=" + today()
                + "&format=pdf&sections=notes").getResponse().getContentAsByteArray();
        com.lowagie.text.pdf.PdfReader reader = new com.lowagie.text.pdf.PdfReader(pdf);
        String fonts = new String(pdf, StandardCharsets.ISO_8859_1);
        assertThat(fonts).contains("NotoSansDevanagari").contains("NotoSans-Regular").doesNotContain("/Helvetica");
        assertThat(reader.getNumberOfPages()).isEqualTo(1);
        assertThat(new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1)).doesNotContain("of 2");
        reader.close();
    }

    @Test
    void teamReportScopes() throws Exception {
        String range = "?from=" + daysFromToday(-30) + "&to=" + today() + "&format=csv";
        String csv = report("rahul", "/api/reports/team" + range + "&recruitIds=" + id("daniel"))
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("daniel,").doesNotContain("ananya,");
        mvc.perform(get("rahul", "/api/reports/team" + range + "&recruitIds=" + id("meera"))).andExpect(status().isForbidden());
        mvc.perform(get("rahul", "/api/reports/team" + range + "&recruitIds=99999")).andExpect(status().isNotFound());
        mvc.perform(get("rahul", "/api/reports/team" + range + "&managerId=" + id("sarah"))).andExpect(status().isForbidden());
        mvc.perform(get("admin", "/api/reports/team" + range)).andExpect(status().isBadRequest());
        mvc.perform(get("admin", "/api/reports/team" + range + "&managerId=" + id("sarah"))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("admin", "/api/reports/team" + range + "&managerId=" + id("ananya"))).andExpect(status().isNotFound());
        mvc.perform(get("ananya", "/api/reports/team" + range)).andExpect(status().isForbidden());
    }

    @Test
    void reportValidationAndAccess() throws Exception {
        String base = "/api/reports/recruits/" + id("ananya");
        mvc.perform(get("ananya", base + "?from=2026-02-01&to=2026-01-01&format=csv")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", base + "?from=2024-01-01&to=2025-06-01&format=csv")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", base + "?from=2026-01-01&to=2026-01-31&format=xlsx")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", base + "?from=2026-01-01&to=2026-01-31&format=csv&sections=foo")).andExpect(status().isBadRequest());
        mvc.perform(get("ananya", base + "?to=2026-01-31&format=csv")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("from"));
        mvc.perform(get("ananya", base + "?from=" + today() + "&to=" + daysFromToday(45) + "&format=csv"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("daniel", base + "?from=2026-01-01&to=2026-01-31&format=csv")).andExpect(status().isForbidden());
        mvc.perform(get("sarah", base + "?from=2026-01-01&to=2026-01-31&format=csv")).andExpect(status().isForbidden());
        mvc.perform(get("admin", "/api/reports/recruits/99999?from=2026-01-01&to=2026-01-31&format=csv"))
                .andExpect(status().isNotFound());
    }
}
