package com.codev.onboardingdiary.report;

import com.codev.onboardingdiary.observability.AppMetrics;
import com.codev.onboardingdiary.observability.AppMetrics.ReportScope;
import com.codev.onboardingdiary.observability.AuditLog;
import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.entry.EntryRules;
import com.codev.onboardingdiary.feedback.FeedbackNoteRepository;
import com.codev.onboardingdiary.issue.IssueRepository;
import com.codev.onboardingdiary.note.GeneralNoteRepository;
import com.codev.onboardingdiary.report.ReportData.RecruitSection;
import com.codev.onboardingdiary.security.AccessPolicy;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.task.TaskRepository;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {

    static final int MAX_RANGE_DAYS = 366;

    public record GeneratedReport(String filename, ReportFormat format, byte[] content) {
    }

    private final UserRepository users;
    private final TaskRepository tasks;
    private final IssueRepository issues;
    private final FeedbackNoteRepository feedback;
    private final GeneralNoteRepository notes;
    private final AccessPolicy access;
    private final EntryRules rules;
    private final CsvReportWriter csv;
    private final PdfReportWriter pdf;
    private final AppMetrics metrics;
    private final AuditLog audit;

    public ReportService(UserRepository users, TaskRepository tasks, IssueRepository issues,
                         FeedbackNoteRepository feedback, GeneralNoteRepository notes, AccessPolicy access,
                         EntryRules rules, CsvReportWriter csv, PdfReportWriter pdf, AppMetrics metrics,
                         AuditLog audit) {
        this.users = users;
        this.tasks = tasks;
        this.issues = issues;
        this.feedback = feedback;
        this.notes = notes;
        this.access = access;
        this.rules = rules;
        this.csv = csv;
        this.pdf = pdf;
        this.metrics = metrics;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public GeneratedReport recruitReport(AppUserDetails caller, Long recruitId, LocalDate from, LocalDate to,
                                         String format, String sections) {
        ReportFormat fmt = ReportFormat.parse(format);
        Set<ReportSection> selected = ReportSection.parse(sections);
        checkRange(from, to);
        User recruit = access.requireReadableRecruit(caller, recruitId);
        ReportData data = new ReportData("Onboarding Diary — " + recruit.getFullName(), from, to, Instant.now(),
                caller.getFullName(), selected, false, List.of(section(recruit, from, to)));
        String filename = "onboarding-diary_" + recruit.getUsername() + "_" + from + "_" + to + "." + fmt.extension();
        GeneratedReport report = new GeneratedReport(filename, fmt, render(fmt, data));
        exported(caller, fmt, ReportScope.RECRUIT, recruit.getUsername(), from, to, report);
        return report;
    }

    @Transactional(readOnly = true)
    public GeneratedReport teamReport(AppUserDetails caller, Long managerId, List<Long> recruitIds, LocalDate from,
                                      LocalDate to, String format, String sections) {
        ReportFormat fmt = ReportFormat.parse(format);
        Set<ReportSection> selected = ReportSection.parse(sections);
        checkRange(from, to);
        User manager;
        if (caller.is(Role.MANAGER)) {
            if (managerId != null && !managerId.equals(caller.getId())) {
                throw ApiException.forbidden("Managers can only export their own team");
            }
            manager = users.findById(caller.getId()).orElseThrow(() -> ApiException.notFound("Manager not found"));
        } else if (caller.is(Role.ADMIN)) {
            if (managerId == null) {
                throw ApiException.invalidField("managerId", "is required");
            }
            manager = users.findById(managerId).filter(u -> u.getRole() == Role.MANAGER)
                    .orElseThrow(() -> ApiException.notFound("Manager not found"));
        } else {
            throw ApiException.forbidden("Only managers and admins can export team reports");
        }
        List<User> team = users.findByManager_IdOrderByFullNameAsc(manager.getId());
        if (recruitIds != null && !recruitIds.isEmpty()) {
            Set<Long> teamIds = new HashSet<>(team.stream().map(User::getId).toList());
            for (Long id : recruitIds) {
                if (!teamIds.contains(id)) {
                    if (!users.existsById(id)) {
                        throw ApiException.notFound("Recruit not found");
                    }
                    throw ApiException.forbidden("Recruit " + id + " is not in this manager's team");
                }
            }
            Set<Long> wanted = new HashSet<>(recruitIds);
            team = team.stream().filter(u -> wanted.contains(u.getId())).toList();
        }
        List<RecruitSection> sectionsData = team.stream().map(r -> section(r, from, to)).toList();
        ReportData data = new ReportData("Team report — " + manager.getFullName(), from, to, Instant.now(),
                caller.getFullName(), selected, true, sectionsData);
        String filename = "team-report_" + manager.getUsername() + "_" + from + "_" + to + "." + fmt.extension();
        GeneratedReport report = new GeneratedReport(filename, fmt, render(fmt, data));
        exported(caller, fmt, ReportScope.TEAM, manager.getUsername(), from, to, report);
        return report;
    }

    private void exported(AppUserDetails caller, ReportFormat fmt, ReportScope scope, String subject, LocalDate from,
                          LocalDate to, GeneratedReport report) {
        metrics.reportExported(fmt, scope);
        audit.info("report.exported", "actor", caller.getUsername(), "format", fmt, "scope", scope, "subject", subject,
                "from", from, "to", to, "bytes", report.content().length);
    }

    private RecruitSection section(User r, LocalDate from, LocalDate to) {
        return new RecruitSection(r.getUsername(), r.getFullName(), r.getJobTitle(), r.getDepartment(),
                r.getStartDate(), r.getManager() == null ? null : r.getManager().getFullName(),
                tasks.findByRecruitIdAndTaskDateBetweenOrderByTaskDateAscCreatedAtAsc(r.getId(), from, to),
                issues.findByRecruitIdAndIssueDateBetweenOrderByIssueDateAscCreatedAtAsc(r.getId(), from, to),
                feedback.findForReport(r.getId(), from, to),
                notes.findByRecruitIdAndNoteDateBetweenOrderByNoteDateAscCreatedAtAsc(r.getId(), from, to));
    }

    private byte[] render(ReportFormat fmt, ReportData data) {
        return fmt == ReportFormat.CSV ? csv.write(data) : pdf.write(data);
    }

    private void checkRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw ApiException.invalidField("from", "must be on or before 'to'");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_RANGE_DAYS) {
            throw ApiException.invalidField("to", "the date range must not exceed " + MAX_RANGE_DAYS + " days");
        }
        if (to.isAfter(rules.today().plusDays(EntryRules.TASK_MAX_FUTURE_DAYS))) {
            throw ApiException.invalidField("to", "must not be more than 30 days in the future");
        }
    }
}
