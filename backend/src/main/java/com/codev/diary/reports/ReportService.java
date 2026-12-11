package com.codev.diary.reports;

import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.dashboard.RecruitProgressItem;
import com.codev.diary.security.AuthenticatedUser;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ReportService {

    static final List<String> AGE_BUCKETS = List.of("0-2d", "3-7d", "8+d");
    static final List<String> PRIORITIES = List.of("HIGH", "MEDIUM", "LOW");

    private final ReportQueryRepository repository;

    public ReportService(ReportQueryRepository repository) {
        this.repository = repository;
    }

    public RecruitProgressReportResponse getRecruitProgress(
            AuthenticatedUser caller, LocalDate from, LocalDate to, Long recruitId) {
        Long managerFilter = validateAndResolveScope(caller, from, to, recruitId);
        List<RecruitProgressItem> items = repository.findRecruitProgress(
                managerFilter, recruitId, toFromTimestamp(from), toToExclusiveTimestamp(to), LocalDate.now(ZoneOffset.UTC));
        return new RecruitProgressReportResponse(from, to, recruitId, items);
    }

    public TaskReportResponse getTaskReport(
            AuthenticatedUser caller, LocalDate from, LocalDate to, Long recruitId) {
        Long managerFilter = validateAndResolveScope(caller, from, to, recruitId);
        List<TaskCategoryStatusItem> items = repository.findTaskCountsByCategoryAndStatus(
                managerFilter, recruitId, toFromTimestamp(from), toToExclusiveTimestamp(to));
        long total = items.stream().mapToLong(TaskCategoryStatusItem::count).sum();
        return new TaskReportResponse(from, to, recruitId, total, items);
    }

    public IssueAgingReportResponse getIssueAgingReport(
            AuthenticatedUser caller, LocalDate from, LocalDate to, Long recruitId) {
        Long managerFilter = validateAndResolveScope(caller, from, to, recruitId);
        List<ReportQueryRepository.OpenIssueRow> rows = repository.findOpenIssuesForAging(
                managerFilter, recruitId, toFromTimestamp(from), toToExclusiveTimestamp(to));

        Instant now = Instant.now();
        Map<String, Long> counts = new HashMap<>();
        for (ReportQueryRepository.OpenIssueRow row : rows) {
            String bucket = ageBucketFor(row.createdAt(), now);
            String key = bucket + "|" + row.priority();
            counts.merge(key, 1L, Long::sum);
        }

        List<IssueAgingBucketItem> items = new ArrayList<>(AGE_BUCKETS.size() * PRIORITIES.size());
        for (String bucket : AGE_BUCKETS) {
            for (String priority : PRIORITIES) {
                long count = counts.getOrDefault(bucket + "|" + priority, 0L);
                items.add(new IssueAgingBucketItem(bucket, priority, count));
            }
        }
        return new IssueAgingReportResponse(from, to, recruitId, rows.size(), items);
    }

    public FeedbackReportResponse getFeedbackReport(
            AuthenticatedUser caller, LocalDate from, LocalDate to, Long recruitId) {
        Long managerFilter = validateAndResolveScope(caller, from, to, recruitId);
        List<FeedbackSummaryItem> items = repository.findFeedbackSummary(
                managerFilter, recruitId, toFromTimestamp(from), toToExclusiveTimestamp(to));
        return new FeedbackReportResponse(from, to, recruitId, items);
    }

    static String ageBucketFor(Instant createdAt, Instant now) {
        long days = Math.max(0L, ChronoUnit.DAYS.between(createdAt, now));
        if (days <= 2) {
            return "0-2d";
        }
        if (days <= 7) {
            return "3-7d";
        }
        return "8+d";
    }

    private Long validateAndResolveScope(AuthenticatedUser caller, LocalDate from, LocalDate to, Long recruitId) {
        if (from != null && to != null && from.isAfter(to)) {
            throw InvalidRequestException.forField("from", "'from' date must not be after 'to' date.");
        }
        Long managerFilter = caller.isManager() ? caller.id() : null;
        if (recruitId != null && !repository.recruitExistsInScope(recruitId, managerFilter)) {
            throw ResourceNotFoundException.of("Recruit", recruitId);
        }
        return managerFilter;
    }

    private static Timestamp toFromTimestamp(LocalDate from) {
        return from != null ? Timestamp.from(from.atStartOfDay(ZoneOffset.UTC).toInstant()) : null;
    }

    private static Timestamp toToExclusiveTimestamp(LocalDate to) {
        return to != null ? Timestamp.from(to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()) : null;
    }
}
