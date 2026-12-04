package com.onboardingdiary.service;

import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.ReportType;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.AdditionalNoteResponse;
import com.onboardingdiary.dto.FeedbackResponse;
import com.onboardingdiary.dto.IssueResponse;
import com.onboardingdiary.dto.TaskResponse;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.export.CombinedReportCsvExporter;
import com.onboardingdiary.export.FeedbackCsvExporter;
import com.onboardingdiary.export.IssueCsvExporter;
import com.onboardingdiary.export.ManagementReportCsvExporter;
import com.onboardingdiary.export.TaskCsvExporter;
import com.onboardingdiary.security.AuthenticatedUser;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds CSV reports from the already role-scoped DTOs of the domain services, so privacy
 * filtering has a single source of truth.
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final TaskService taskService;
    private final IssueService issueService;
    private final FeedbackService feedbackService;
    private final AdditionalNoteService noteService;
    private final RecruitLookupService recruitLookupService;
    private final TaskCsvExporter taskCsvExporter;
    private final IssueCsvExporter issueCsvExporter;
    private final FeedbackCsvExporter feedbackCsvExporter;
    private final CombinedReportCsvExporter combinedCsvExporter;
    private final ProgressAggregator progressAggregator;
    private final ManagementReportService managementReportService;
    private final ManagementReportCsvExporter managementReportCsvExporter;

    @Transactional(readOnly = true)
    public byte[] exportReport(
            AuthenticatedUser currentUser,
            ReportType type,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            boolean includeNotes,
            boolean includeDrafts
    ) {
        return exportReport(currentUser, type, from, to, recruitId, null, null, includeNotes, includeDrafts);
    }

    @Transactional(readOnly = true)
    public byte[] exportReport(
            AuthenticatedUser currentUser,
            ReportType type,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID managerId,
            UUID departmentId,
            boolean includeNotes,
            boolean includeDrafts
    ) {
        if (type == null) {
            throw new BadRequestException("REPORT_TYPE_REQUIRED", "Report type is required.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "Start date cannot be after end date.");
        }
        UserRole role = currentUser.role();
        if (role != UserRole.RECRUIT && role != UserRole.MANAGER && role != UserRole.ADMIN) {
            throw new ForbiddenException("FORBIDDEN", "You do not have access to reports.");
        }

        if (type == ReportType.RECRUIT_PROGRESS) {
            UUID targetRecruitId = role == UserRole.RECRUIT ? currentUser.id() : recruitId;
            if (targetRecruitId == null) {
                throw new BadRequestException("RECRUIT_REQUIRED", "Select a recruit for the Progress Summary report.");
            }
            return managementReportCsvExporter.exportRecruitProgress(
                    progressAggregator.forRecruit(currentUser, targetRecruitId, from, to)
            );
        }
        if (type == ReportType.TEAM_ROLLUP) {
            return managementReportCsvExporter.exportTeamRollup(
                    managementReportService.getTeamRollup(currentUser, recruitId, managerId, departmentId, from, to)
            );
        }
        if (type == ReportType.OPEN_RISKS) {
            return managementReportCsvExporter.exportOpenRisks(
                    managementReportService.getOpenRisks(currentUser, recruitId, managerId, departmentId, from, to)
            );
        }
        if (type == ReportType.FEEDBACK_THEMES) {
            return managementReportCsvExporter.exportFeedbackThemes(
                    managementReportService.getFeedbackThemes(currentUser, recruitId, managerId, departmentId, from, to)
            );
        }

        if (role == UserRole.RECRUIT) {
            recruitId = null;
        }
        recruitLookupService.assertRecruitInScope(
                currentUser, recruitId, "You can only generate reports for recruits you manage."
        );
        // Drafts/private records are only ever returned to their owner; the toggle applies to Recruits only.
        boolean ownDrafts = role == UserRole.RECRUIT && includeDrafts;
        boolean includeRecruitColumn = role != UserRole.RECRUIT;

        return switch (type) {
            case TASKS -> taskCsvExporter.export(tasks(currentUser, from, to, recruitId, ownDrafts), includeRecruitColumn);
            case ISSUES -> issueCsvExporter.export(issues(currentUser, from, to, recruitId, ownDrafts), includeRecruitColumn);
            case FEEDBACK -> feedbackCsvExporter.export(
                    feedback(currentUser, from, to, recruitId, ownDrafts), includeRecruitColumn
            );
            case COMBINED -> combinedCsvExporter.export(
                    tasks(currentUser, from, to, recruitId, ownDrafts),
                    issues(currentUser, from, to, recruitId, ownDrafts),
                    feedback(currentUser, from, to, recruitId, ownDrafts),
                    includeNotes ? notes(currentUser, from, to, recruitId, ownDrafts) : List.of()
            );
            default -> throw new BadRequestException("UNSUPPORTED_REPORT_TYPE", "Unsupported report type.");
        };
    }

    private List<TaskResponse> tasks(AuthenticatedUser u, LocalDate from, LocalDate to, UUID recruitId, boolean drafts) {
        List<TaskStatus> statuses = drafts ? null : excluding(TaskStatus.values(), TaskStatus.DRAFT);
        return taskService.listAllTasks(u, statuses, null, null, from, to, recruitId, null, null, null, null, null, null);
    }

    private List<IssueResponse> issues(AuthenticatedUser u, LocalDate from, LocalDate to, UUID recruitId, boolean drafts) {
        List<IssueStatus> statuses = drafts ? null : excluding(IssueStatus.values(), IssueStatus.DRAFT);
        return issueService.listAllIssues(u, statuses, null, from, to, recruitId, null, null, null, null);
    }

    private List<FeedbackResponse> feedback(
            AuthenticatedUser u, LocalDate from, LocalDate to, UUID recruitId, boolean drafts
    ) {
        List<FeedbackStatus> statuses = drafts ? null : excluding(FeedbackStatus.values(), FeedbackStatus.DRAFT);
        return feedbackService.listAllFeedback(u, statuses, null, from, to, recruitId, null, null);
    }

    private List<AdditionalNoteResponse> notes(
            AuthenticatedUser u, LocalDate from, LocalDate to, UUID recruitId, boolean drafts
    ) {
        List<NoteStatus> statuses = drafts ? null : excluding(NoteStatus.values(), NoteStatus.PRIVATE);
        return noteService.listAllNotes(u, statuses, null, null, null, from, to, recruitId, null, null);
    }

    private static <E extends Enum<E>> List<E> excluding(E[] values, E excluded) {
        return Arrays.stream(values).filter(v -> v != excluded).toList();
    }
}
