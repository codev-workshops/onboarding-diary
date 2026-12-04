package com.onboardingdiary.service;

import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.CommentRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Removes polymorphic children (no FK to the parent) before a diary record is deleted (ADR-27). */
@Component
@RequiredArgsConstructor
public class DiaryChildCleaner {

    private final CommentRepository commentRepository;
    private final AuditEventRepository auditEventRepository;

    public void deleteChildren(DiaryEntityType type, UUID parentId) {
        commentRepository.deleteForEntity(type, parentId);
        auditEventRepository.deleteForEntity(type, parentId);
    }
}
