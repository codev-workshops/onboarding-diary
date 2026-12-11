package com.codev.diary.issues;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueCommentRepository extends JpaRepository<IssueComment, Long> {

    Page<IssueComment> findByIssueId(Long issueId, Pageable pageable);

    Optional<IssueComment> findByIdAndIssueId(Long id, Long issueId);
}
