package com.codev.onboardingdiary.report;

import com.codev.onboardingdiary.feedback.FeedbackNote;
import com.codev.onboardingdiary.issue.Issue;
import com.codev.onboardingdiary.note.GeneralNote;
import com.codev.onboardingdiary.task.Task;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Everything a report writer needs, loaded and authorised up front. */
public record ReportData(String title, LocalDate from, LocalDate to, Instant generatedAt, String generatedBy,
                         Set<ReportSection> sections, boolean team, List<RecruitSection> recruits) {

    public record RecruitSection(String username, String fullName, String jobTitle, String department,
                                 LocalDate startDate, String managerName, List<Task> tasks, List<Issue> issues,
                                 List<FeedbackNote> feedback, List<GeneralNote> notes) {
    }
}
