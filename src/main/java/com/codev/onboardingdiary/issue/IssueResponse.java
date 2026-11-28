package com.codev.onboardingdiary.issue;

import com.codev.onboardingdiary.common.TagUtils;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record IssueResponse(Long id, Long recruitId, String title, String description, LocalDate issueDate,
                            IssueCategory category, IssueSeverity severity, IssueStatus status, String resolution,
                            Instant resolvedAt, List<String> tags, Instant createdAt, Instant updatedAt,
                            int version) {

    public static IssueResponse of(Issue i) {
        return new IssueResponse(i.getId(), i.getRecruit().getId(), i.getTitle(), i.getDescription(),
                i.getIssueDate(), i.getCategory(), i.getSeverity(), i.getStatus(), i.getResolution(),
                i.getResolvedAt(), TagUtils.toList(i.getTags()), i.getCreatedAt(), i.getUpdatedAt(), i.getVersion());
    }
}
