package com.codev.onboardingdiary.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.codev.onboardingdiary.feedback.FeedbackNote;
import com.codev.onboardingdiary.feedback.FeedbackSentiment;
import com.codev.onboardingdiary.feedback.FeedbackSource;
import com.codev.onboardingdiary.issue.Issue;
import com.codev.onboardingdiary.issue.IssueCategory;
import com.codev.onboardingdiary.issue.IssueSeverity;
import com.codev.onboardingdiary.issue.IssueStatus;
import com.codev.onboardingdiary.note.GeneralNote;
import com.codev.onboardingdiary.report.ReportData.RecruitSection;
import com.codev.onboardingdiary.task.Task;
import com.codev.onboardingdiary.task.TaskPriority;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Every exported column, for every formula trigger character, must come out neutralised. */
class CsvInjectionTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 2);

    @ParameterizedTest
    @ValueSource(strings = {"=", "+", "-", "@", "\t", "\r"})
    void everyColumnIsNeutralised(String trigger) throws Exception {
        String p = trigger + "HYPERLINK(\"http://evil\",\"x\")";
        User author = new User("mgr", "m@example.com", "x", p + "author", Role.MANAGER);

        Task task = new Task();
        task.setTitle(p + "title");
        task.setDescription(p + "description");
        task.setTaskDate(DAY);
        task.setPriority(TaskPriority.HIGH);
        task.setTags(p + "tag1,tag2");

        Issue issue = new Issue();
        issue.setTitle(p + "issue");
        issue.setDescription(p + "issue-description");
        issue.setResolution(p + "resolution");
        issue.setIssueDate(DAY.plusDays(1));
        issue.setCategory(IssueCategory.ACCESS);
        issue.setSeverity(IssueSeverity.LOW);
        issue.changeStatus(IssueStatus.RESOLVED);
        issue.setTags(p + "issue-tag");

        Issue resolutionOnly = new Issue();
        resolutionOnly.setTitle("plain");
        resolutionOnly.setResolution(p + "resolution-only");
        resolutionOnly.setIssueDate(DAY.plusDays(2));
        resolutionOnly.setCategory(IssueCategory.ACCESS);
        resolutionOnly.setSeverity(IssueSeverity.LOW);

        FeedbackNote fb = new FeedbackNote();
        fb.setAuthor(author);
        fb.setFeedbackDate(DAY.plusDays(3));
        fb.setSource(FeedbackSource.PEER);
        fb.setSentiment(FeedbackSentiment.POSITIVE);
        fb.setContent(p + "content");
        fb.setTags(p + "fb-tag");
        FeedbackNote anonymous = new FeedbackNote();
        anonymous.setAuthor(author);
        anonymous.setFeedbackDate(DAY.plusDays(4));
        anonymous.setSource(FeedbackSource.PEER);
        anonymous.setSentiment(FeedbackSentiment.NEUTRAL);
        anonymous.setContent(p + "content-only");
        FeedbackNote givenBy = new FeedbackNote();
        givenBy.setAuthor(author);
        givenBy.setFeedbackDate(DAY.plusDays(5));
        givenBy.setSource(FeedbackSource.PEER);
        givenBy.setSentiment(FeedbackSentiment.NEUTRAL);
        givenBy.setGivenBy(p + "givenBy");
        givenBy.setContent("ok");

        GeneralNote note = new GeneralNote();
        note.setTitle(p + "note");
        note.setContent(p + "note-content");
        note.setNoteDate(DAY.plusDays(6));
        note.setTags(p + "note-tag");

        RecruitSection section = new RecruitSection(p + "user", p + "Full Name", p + "job", p + "dept", DAY,
                p + "manager", List.of(task), List.of(issue, resolutionOnly), List.of(fb, anonymous, givenBy),
                List.of(note));
        ReportData data = new ReportData(p + "title", DAY, DAY.plusDays(30), Instant.now(), p + "by",
                EnumSet.allOf(ReportSection.class), false, List.of(section));

        String csv = new String(new CsvReportWriter().write(data), StandardCharsets.UTF_8).substring(1);
        List<CSVRecord> records = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get()
                .parse(new StringReader(csv)).getRecords();
        assertThat(records).hasSize(7);
        List<String> cells = new ArrayList<>();
        records.forEach(r -> r.forEach(cells::add));
        assertThat(cells).allSatisfy(cell -> assertThat(cell).doesNotStartWith("=").doesNotStartWith("+")
                .doesNotStartWith("-").doesNotStartWith("@").doesNotStartWith("\t").doesNotStartWith("\r"));
        for (String column : new String[] {"recruit_username", "recruit_name", "title", "tags", "details",
                "author"}) {
            assertThat(records).as(column).anySatisfy(r -> assertThat(r.get(column)).startsWith("'" + trigger));
        }
        assertThat(records.get(0).get("title")).isEqualTo("'" + p + "title");
        assertThat(records.get(0).get("details")).isEqualTo("'" + p + "description");
        assertThat(records.get(0).get("tags")).isEqualTo("'" + p.replace(',', ';') + "tag1;tag2");
        assertThat(records.get(1).get("details")).isEqualTo("'" + p + "issue-description | Resolution: " + p
                + "resolution");
        assertThat(records.get(2).get("details")).isEqualTo("Resolution: " + p + "resolution-only");
        assertThat(records.get(4).get("details")).isEqualTo("'" + p + "content-only");
        assertThat(records.get(5).get("details")).isEqualTo("Given by: " + p + "givenBy | ok");
        assertThat(records.get(3).get("author")).isEqualTo("'" + p + "author");
    }
}
