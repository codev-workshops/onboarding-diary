package com.codev.onboardingdiary.issue;

import static com.codev.onboardingdiary.entry.EntrySpecs.dateBetween;
import static com.codev.onboardingdiary.entry.EntrySpecs.eq;
import static com.codev.onboardingdiary.entry.EntrySpecs.recruit;
import static com.codev.onboardingdiary.entry.EntrySpecs.tag;
import static com.codev.onboardingdiary.entry.EntrySpecs.text;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.common.DateRange;
import com.codev.onboardingdiary.common.FieldErrors;
import com.codev.onboardingdiary.common.PageResponse;
import com.codev.onboardingdiary.common.Paging;
import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.entry.EntryRules;
import com.codev.onboardingdiary.observability.AppMetrics;
import com.codev.onboardingdiary.security.AccessPolicy;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.user.User;
import jakarta.persistence.criteria.Order;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.query.QueryUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IssueService {

    private static final Map<String, String> SORTS = Map.of("issueDate", "issueDate", "title", "title",
            "status", "status", "severity", "severity", "category", "category", "createdAt", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("issueDate"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    private final IssueRepository issues;
    private final AccessPolicy access;
    private final EntryRules rules;
    private final AppMetrics metrics;

    public IssueService(IssueRepository issues, AccessPolicy access, EntryRules rules, AppMetrics metrics) {
        this.issues = issues;
        this.access = access;
        this.rules = rules;
        this.metrics = metrics;
    }

    @Transactional(readOnly = true)
    public PageResponse<IssueResponse> list(AppUserDetails caller, Long recruitId, LocalDate from, LocalDate to,
                                            IssueStatus status, IssueSeverity severity, IssueCategory category,
                                            String tagFilter, String q, Boolean openFirst, Integer page,
                                            Integer size, String sort) {
        DateRange.ofOptional(from, to);
        DateRange.checkQuery(q);
        User owner = access.resolveListRecruit(caller, recruitId);
        Pageable requested = Paging.of(page, size, sort, SORTS, DEFAULT_SORT);
        Specification<Issue> spec = Specification.<Issue>where(recruit(owner.getId()))
                .and(dateBetween("issueDate", from, to))
                .and(eq("status", status))
                .and(eq("severity", severity))
                .and(eq("category", category))
                .and(tag(tagFilter))
                .and(text(q, "title", "description", "resolution"));
        Pageable pageable = requested;
        if (!Boolean.FALSE.equals(openFirst)) {
            spec = spec.and(openFirstOrdering(requested.getSort()));
            pageable = PageRequest.of(requested.getPageNumber(), requested.getPageSize());
        }
        return PageResponse.of(issues.findAll(spec, pageable), IssueResponse::of);
    }

    /** Orders unresolved issues before resolved ones, then by the requested sort (skipped for count queries). */
    private static Specification<Issue> openFirstOrdering(Sort sort) {
        return (root, query, cb) -> {
            if (query.getResultType() != Long.class && query.getResultType() != long.class) {
                List<Order> orders = new ArrayList<>();
                orders.add(cb.asc(cb.selectCase().when(cb.equal(root.get("status"), IssueStatus.RESOLVED), 1)
                        .otherwise(0)));
                orders.addAll(QueryUtils.toOrders(sort, root, cb));
                query.orderBy(orders);
            }
            return null;
        };
    }

    @Transactional(readOnly = true)
    public IssueResponse get(AppUserDetails caller, Long id) {
        Issue issue = find(id);
        access.checkRead(caller, issue.getRecruit());
        return IssueResponse.of(issue);
    }

    @Transactional
    public IssueResponse create(AppUserDetails caller, IssueRequest req) {
        User owner = access.requireOwnRecruit(caller);
        if (req.status() == IssueStatus.RESOLVED) {
            throw ApiException.invalidField("status", "a new issue must be OPEN or IN_PROGRESS");
        }
        Issue issue = new Issue();
        issue.setRecruit(owner);
        apply(issue, req);
        IssueResponse created = IssueResponse.of(issues.save(issue));
        metrics.entryCreated(AppMetrics.EntryType.ISSUE);
        return created;
    }

    @Transactional
    public IssueResponse update(AppUserDetails caller, Long id, IssueRequest req) {
        Issue issue = find(id);
        access.checkWriteEntry(caller, issue.getRecruit());
        issue.checkVersion(req.version());
        apply(issue, req);
        issues.flush();
        return IssueResponse.of(issue);
    }

    @Transactional
    public void delete(AppUserDetails caller, Long id) {
        Issue issue = find(id);
        access.checkWriteEntry(caller, issue.getRecruit());
        issues.delete(issue);
    }

    private void apply(Issue issue, IssueRequest req) {
        IssueStatus status = req.status() == null ? IssueStatus.OPEN : req.status();
        FieldErrors errors = new FieldErrors();
        rules.notInFuture(errors, "issueDate", req.issueDate());
        if (status == IssueStatus.RESOLVED && req.resolution() == null) {
            errors.add("resolution", "is required when the issue is resolved");
        }
        errors.throwIfAny();
        issue.setTitle(req.title());
        issue.setDescription(req.description());
        issue.setIssueDate(req.issueDate());
        issue.setCategory(req.category());
        issue.setSeverity(req.severity() == null ? IssueSeverity.MEDIUM : req.severity());
        if (req.resolution() != null) {
            issue.setResolution(req.resolution());
        }
        issue.changeStatus(status);
        issue.setTags(TagUtils.normalize(req.tags()));
    }

    private Issue find(Long id) {
        return issues.findById(id).orElseThrow(() -> ApiException.notFound("Issue not found"));
    }
}
