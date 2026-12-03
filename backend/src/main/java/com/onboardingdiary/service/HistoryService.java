package com.onboardingdiary.service;

import com.onboardingdiary.domain.AuditEvent;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.dto.HistoryEntryResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Field-level history of a diary record (US-62); draft-time rows are shown to the record's creator only. */
@Service
@RequiredArgsConstructor
public class HistoryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));

    private final DiaryRecordResolver records;
    private final AuditEventRepository auditEventRepository;

    @Transactional(readOnly = true)
    public PageResponse<HistoryEntryResponse> history(AuthenticatedUser user, DiaryEntityType type, UUID id,
                                                      int page, int size) {
        DiaryRecordResolver.Parent parent = records.resolve(user, type, id, false);
        boolean includeDraft = parent.creatorId().equals(user.id());
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                NEWEST_FIRST);
        return PageResponse.from(auditEventRepository.findHistory(type, id, includeDraft, pageable)
                .map(HistoryService::toResponse));
    }

    private static HistoryEntryResponse toResponse(AuditEvent e) {
        return new HistoryEntryResponse(e.getId(), e.getActor().getId(), e.getActor().getName(),
                e.getActor().getRole(), e.getOccurredAt(), e.getField(), e.getOldValue(), e.getNewValue());
    }
}
