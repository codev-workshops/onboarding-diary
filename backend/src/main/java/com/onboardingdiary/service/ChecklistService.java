package com.onboardingdiary.service;

import com.onboardingdiary.domain.Checklist;
import com.onboardingdiary.domain.ChecklistCreationMode;
import com.onboardingdiary.domain.ChecklistItem;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistDetailResponse;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistItemRequest;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistItemResponse;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistSummaryResponse;
import com.onboardingdiary.dto.ChecklistDtos.CreateChecklistRequest;
import com.onboardingdiary.dto.ChecklistDtos.DuplicateChecklistRequest;
import com.onboardingdiary.dto.ChecklistDtos.SetChecklistEnabledRequest;
import com.onboardingdiary.dto.ChecklistDtos.UpdateChecklistRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.ChecklistItemRepository;
import com.onboardingdiary.repository.ChecklistRepository;
import com.onboardingdiary.repository.ChecklistRunRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChecklistService {

    private final ChecklistRepository checklistRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final ChecklistRunRepository checklistRunRepository;
    private final DepartmentRepository departmentRepository;
    private final TaskCategoryRepository taskCategoryRepository;
    private final UserRepository userRepository;
    private final ChecklistPermissionPolicy permissionPolicy;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public List<ChecklistSummaryResponse> list(
            AuthenticatedUser currentUser,
            UUID departmentId,
            ChecklistCreationMode mode,
            Boolean enabled
    ) {
        UUID managerDeptId = permissionPolicy.requireManagerOrAdminDepartmentScope(currentUser);
        if (managerDeptId != null) {
            if (departmentId != null && !managerDeptId.equals(departmentId)) {
                permissionPolicy.assertCanFilterOrCreateDepartment(currentUser, departmentId);
            }
            departmentId = managerDeptId;
        }

        UUID effectiveDeptId = departmentId;
        Specification<Checklist> spec = (root, cq, cb) -> {
            if (cq != null && cq.getResultType() != Long.class) {
                root.fetch("department", JoinType.INNER);
            }
            List<Predicate> preds = new ArrayList<>();
            if (effectiveDeptId != null) {
                preds.add(cb.equal(root.get("department").get("id"), effectiveDeptId));
            }
            if (mode != null) {
                preds.add(cb.equal(root.get("creationMode"), mode));
            }
            if (enabled != null) {
                preds.add(cb.equal(root.get("enabled"), enabled));
            }
            return cb.and(preds.toArray(Predicate[]::new));
        };

        List<Checklist> checklists = checklistRepository.findAll(spec, Sort.by(Sort.Order.asc("name")));
        if (checklists.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = checklists.stream().map(Checklist::getId).toList();
        Map<UUID, Long> rowCounts = toCountMap(checklistItemRepository.countByChecklistIds(ids));
        Map<UUID, Long> runCounts = toCountMap(checklistRunRepository.countByChecklistIds(ids));

        return checklists.stream()
                .map(c -> new ChecklistSummaryResponse(
                        c.getId(),
                        c.getDepartment().getId(),
                        c.getDepartment().getName(),
                        c.getName(),
                        c.getDescription(),
                        c.getCreationMode(),
                        c.isEnabled(),
                        rowCounts.getOrDefault(c.getId(), 0L),
                        runCounts.getOrDefault(c.getId(), 0L),
                        c.getVersion(),
                        c.getUpdatedAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public ChecklistDetailResponse get(AuthenticatedUser currentUser, UUID id) {
        Checklist checklist = checklistRepository.findWithDetailsById(id)
                .orElseThrow(ChecklistService::notFound);
        permissionPolicy.assertCanAccessChecklist(currentUser, checklist);
        return toDetailResponse(checklist);
    }

    @Transactional(rollbackFor = Exception.class)
    public ChecklistDetailResponse create(AuthenticatedUser currentUser, CreateChecklistRequest request) {
        permissionPolicy.assertCanFilterOrCreateDepartment(currentUser, request.departmentId());
        Department department = requireActiveDepartment(request.departmentId());
        String name = normalizeName(request.name());
        String nameKey = Checklist.normalizeNameKey(name);
        if (checklistRepository.existsByDepartmentIdAndNameKey(department.getId(), nameKey)) {
            throw new ConflictException("CHECKLIST_NAME_TAKEN",
                    "A checklist with that name already exists in this department.");
        }

        User creator = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        Checklist checklist = new Checklist();
        checklist.setDepartment(department);
        checklist.setName(name);
        checklist.setDescription(trimNullable(request.description()));
        checklist.setCreationMode(request.creationMode());
        boolean wantEnabled = Boolean.TRUE.equals(request.enabled());
        checklist.setEnabled(wantEnabled);
        checklist.setCreatedBy(creator);
        checklist.refreshNameKey();

        List<ChecklistItemRequest> itemReqs = request.items() == null ? List.of() : request.items();
        replaceItems(checklist, itemReqs, department.getId(), wantEnabled);

        try {
            Checklist saved = checklistRepository.saveAndFlush(checklist);
            return toDetailResponse(checklistRepository.findWithDetailsById(saved.getId()).orElse(saved));
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("CHECKLIST_NAME_TAKEN",
                    "A checklist with that name already exists in this department.");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ChecklistDetailResponse update(AuthenticatedUser currentUser, UUID id, UpdateChecklistRequest request) {
        Checklist checklist = checklistRepository.findByIdForUpdate(id)
                .orElseThrow(ChecklistService::notFound);
        permissionPolicy.assertCanAccessChecklist(currentUser, checklist);
        checkVersion(checklist, request.version());

        Department targetDepartment = checklist.getDepartment();
        if (!Objects.equals(targetDepartment.getId(), request.departmentId())) {
            permissionPolicy.assertCanFilterOrCreateDepartment(currentUser, request.departmentId());
            if (checklistRunRepository.existsByChecklistId(id)) {
                throw new ConflictException("CHECKLIST_HAS_RUNS",
                        "Department cannot be changed after the checklist has been run. Use Duplicate instead.");
            }
            targetDepartment = requireActiveDepartment(request.departmentId());
        }

        String name = normalizeName(request.name());
        String nameKey = Checklist.normalizeNameKey(name);
        if (checklistRepository.existsByDepartmentIdAndNameKeyAndIdNot(targetDepartment.getId(), nameKey, id)) {
            throw new ConflictException("CHECKLIST_NAME_TAKEN",
                    "A checklist with that name already exists in this department.");
        }

        checklist.setDepartment(targetDepartment);
        checklist.setName(name);
        checklist.setDescription(trimNullable(request.description()));
        checklist.setCreationMode(request.creationMode());
        checklist.setEnabled(request.enabled());
        checklist.refreshNameKey();

        List<ChecklistItemRequest> itemReqs = request.items() == null ? List.of() : request.items();
        replaceItems(checklist, itemReqs, targetDepartment.getId(), request.enabled());

        try {
            entityManager.lock(checklist, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
            Checklist saved = checklistRepository.saveAndFlush(checklist);
            return toDetailResponse(checklistRepository.findWithDetailsById(saved.getId()).orElse(saved));
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("CHECKLIST_NAME_TAKEN",
                    "A checklist with that name already exists in this department.");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ChecklistDetailResponse setEnabled(
            AuthenticatedUser currentUser,
            UUID id,
            SetChecklistEnabledRequest request
    ) {
        Checklist checklist = checklistRepository.findByIdForUpdate(id)
                .orElseThrow(ChecklistService::notFound);
        permissionPolicy.assertCanAccessChecklist(currentUser, checklist);
        checkVersion(checklist, request.version());

        if (request.enabled()) {
            validateItemsForEnable(checklist.getItems(), checklist.getDepartment().getId());
        }
        checklist.setEnabled(request.enabled());
        Checklist saved = checklistRepository.saveAndFlush(checklist);
        return toDetailResponse(checklistRepository.findWithDetailsById(saved.getId()).orElse(saved));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(AuthenticatedUser currentUser, UUID id) {
        Checklist checklist = checklistRepository.findByIdForUpdate(id)
                .orElseThrow(ChecklistService::notFound);
        permissionPolicy.assertCanAccessChecklist(currentUser, checklist);
        if (checklistRunRepository.existsByChecklistId(id)) {
            throw new ConflictException("CHECKLIST_HAS_RUNS",
                    "This checklist has already been run and cannot be deleted. Disable it instead.");
        }
        try {
            checklistRepository.delete(checklist);
            checklistRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("CHECKLIST_HAS_RUNS",
                    "This checklist has already been run and cannot be deleted. Disable it instead.");
        }
    }

    @CacheEvict(value = ReferenceDataService.TASK_CATEGORIES_CACHE, allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public ChecklistDetailResponse duplicate(
            AuthenticatedUser currentUser,
            UUID id,
            DuplicateChecklistRequest request
    ) {
        permissionPolicy.assertAdminOnly(currentUser);
        Checklist source = checklistRepository.findWithDetailsById(id)
                .orElseThrow(ChecklistService::notFound);
        Department targetDepartment = requireActiveDepartment(request.departmentId());

        String baseName = request.name() == null || request.name().isBlank()
                ? source.getName()
                : normalizeName(request.name());
        String finalName = resolveCopyName(targetDepartment.getId(), baseName);

        User creator = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        Checklist copy = new Checklist();
        copy.setDepartment(targetDepartment);
        copy.setName(finalName);
        copy.setDescription(source.getDescription());
        copy.setCreationMode(source.getCreationMode());
        copy.setEnabled(false);
        copy.setCreatedBy(creator);
        copy.refreshNameKey();

        // Map categories per Section 12.1.4 & 23.4
        Map<UUID, TaskCategory> createdCategoriesBySourceId = new LinkedHashMap<>();
        List<ChecklistItem> sortedSourceItems = source.getItems().stream()
                .sorted(Comparator.comparingInt(ChecklistItem::getSortOrder))
                .toList();

        int order = 0;
        for (ChecklistItem srcItem : sortedSourceItems) {
            ChecklistItem dstItem = new ChecklistItem();
            dstItem.setChecklist(copy);
            dstItem.setSortOrder(order++);
            dstItem.setTitle(srcItem.getTitle());
            dstItem.setDescription(srcItem.getDescription());
            dstItem.setPriority(srcItem.getPriority());
            dstItem.setDueInDays(srcItem.getDueInDays());
            dstItem.setEstimateHours(srcItem.getEstimateHours());
            dstItem.setCategory(mapCategoryForDuplicate(
                    srcItem.getCategory(), targetDepartment, request.createMissingCategories(), createdCategoriesBySourceId
            ));
            copy.getItems().add(dstItem);
        }

        Checklist saved = checklistRepository.saveAndFlush(copy);
        return toDetailResponse(checklistRepository.findWithDetailsById(saved.getId()).orElse(saved));
    }

    private TaskCategory mapCategoryForDuplicate(
            TaskCategory sourceCategory,
            Department targetDepartment,
            boolean createMissingCategories,
            Map<UUID, TaskCategory> createdCache
    ) {
        if (sourceCategory == null) {
            return null;
        }
        // Global category: keep as-is
        if (sourceCategory.getDepartment() == null) {
            return sourceCategory;
        }
        // Same department: keep if active
        if (sourceCategory.getDepartment().getId().equals(targetDepartment.getId()) && sourceCategory.isActive()) {
            return sourceCategory;
        }
        // Look for active category in target department with same name (case-insensitive)
        List<TaskCategory> matches = taskCategoryRepository.findByNameInDepartment(
                sourceCategory.getName(), targetDepartment.getId()
        );
        for (TaskCategory match : matches) {
            if (match.isActive()) {
                return match;
            }
        }
        if (!createMissingCategories) {
            return null;
        }
        TaskCategory alreadyCreated = createdCache.get(sourceCategory.getId());
        if (alreadyCreated != null) {
            return alreadyCreated;
        }
        String newCode = (sourceCategory.getCode() + "_" + targetDepartment.getCode())
                .toUpperCase(Locale.ROOT);
        if (newCode.length() > 32) {
            newCode = newCode.substring(0, 32);
        }
        if (taskCategoryRepository.existsByCodeIgnoreCase(newCode)) {
            throw new ConflictException("DUPLICATE_CODE",
                    "Category code '" + newCode + "' already exists in the system.");
        }
        TaskCategory created = new TaskCategory();
        created.setCode(newCode);
        created.setName(sourceCategory.getName());
        created.setDepartment(targetDepartment);
        created.setActive(true);
        created.refreshNameKey();
        try {
            TaskCategory persisted = taskCategoryRepository.saveAndFlush(created);
            createdCache.put(sourceCategory.getId(), persisted);
            return persisted;
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("DUPLICATE_CODE",
                    "Category code '" + newCode + "' already exists in the system.");
        }
    }

    private String resolveCopyName(UUID departmentId, String baseName) {
        if (!checklistRepository.existsByDepartmentIdAndNameKey(departmentId, Checklist.normalizeNameKey(baseName))) {
            return baseName;
        }
        String suffix = " (copy)";
        String candidate = truncateWithSuffix(baseName, suffix, 100);
        if (!checklistRepository.existsByDepartmentIdAndNameKey(departmentId, Checklist.normalizeNameKey(candidate))) {
            return candidate;
        }
        for (int i = 2; i < 100; i++) {
            String numbered = truncateWithSuffix(baseName, " (copy " + i + ")", 100);
            if (!checklistRepository.existsByDepartmentIdAndNameKey(departmentId, Checklist.normalizeNameKey(numbered))) {
                return numbered;
            }
        }
        throw new ConflictException("CHECKLIST_NAME_TAKEN",
                "A checklist with that name already exists in the target department.");
    }

    private static String truncateWithSuffix(String base, String suffix, int maxLen) {
        int maxBase = maxLen - suffix.length();
        String trimmed = base.length() > maxBase ? base.substring(0, maxBase).trim() : base;
        return trimmed + suffix;
    }

    private void replaceItems(
            Checklist checklist,
            List<ChecklistItemRequest> requests,
            UUID departmentId,
            boolean validatingForEnable
    ) {
        checklist.getItems().clear();
        checklistRepository.flush();

        List<ChecklistItemRequest> sorted = requests.stream()
                .sorted(Comparator.comparingInt(ChecklistItemRequest::sortOrder))
                .toList();

        int order = 0;
        for (ChecklistItemRequest req : sorted) {
            ChecklistItem item = new ChecklistItem();
            item.setChecklist(checklist);
            item.setSortOrder(order++);
            String title = req.title() == null ? "" : req.title().trim();
            if (title.isEmpty() || title.length() > 200) {
                throw new BadRequestException("CHECKLIST_ROW_INVALID",
                        "Row " + order + ": title must be between 1 and 200 characters.");
            }
            item.setTitle(title);
            item.setDescription(trimNullable(req.description()));
            if (req.priority() == null) {
                throw new BadRequestException("CHECKLIST_ROW_INVALID",
                        "Row " + order + ": priority is required.");
            }
            item.setPriority(req.priority());
            if (req.dueInDays() != null && req.dueInDays() < 0) {
                throw new BadRequestException("CHECKLIST_ROW_INVALID",
                        "Row " + order + ": due in days must be 0 or greater.");
            }
            item.setDueInDays(req.dueInDays());
            if (req.estimateHours() != null && req.estimateHours().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException("CHECKLIST_ROW_INVALID",
                        "Row " + order + ": estimate hours must be greater than 0.");
            }
            item.setEstimateHours(req.estimateHours());

            if (req.categoryId() != null) {
                TaskCategory cat = taskCategoryRepository.findById(req.categoryId())
                        .orElseThrow(() -> new BadRequestException("CHECKLIST_ROW_INVALID",
                                "Row " + (item.getSortOrder() + 1) + ": selected category does not exist."));
                if (!isCategoryValidForDepartment(cat, departmentId)) {
                    throw new BadRequestException("CHECKLIST_ROW_INVALID",
                            "Row " + (item.getSortOrder() + 1)
                                    + ": category must be active and either Global or in the checklist's department.");
                }
                item.setCategory(cat);
            } else {
                item.setCategory(null);
            }
            checklist.getItems().add(item);
        }

        if (validatingForEnable) {
            validateItemsForEnable(checklist.getItems(), departmentId);
        }
    }

    public static void validateItemsForEnable(List<ChecklistItem> items, UUID departmentId) {
        if (items == null || items.isEmpty()) {
            throw new BadRequestException("CHECKLIST_EMPTY",
                    "A checklist must have at least one task template row before it can be enabled.");
        }
        List<Integer> invalidRows = findInvalidRows(items, departmentId);
        if (!invalidRows.isEmpty()) {
            throw new BadRequestException("CHECKLIST_ROW_INVALID",
                    "Fix invalid row(s) " + invalidRows + " (missing title or inactive/out-of-scope category) before enabling.");
        }
    }

    public static List<Integer> findInvalidRows(List<ChecklistItem> items, UUID departmentId) {
        List<Integer> invalid = new ArrayList<>();
        List<ChecklistItem> sorted = items.stream()
                .sorted(Comparator.comparingInt(ChecklistItem::getSortOrder))
                .toList();
        for (int i = 0; i < sorted.size(); i++) {
            ChecklistItem item = sorted.get(i);
            boolean ok = item.getTitle() != null && !item.getTitle().isBlank()
                    && item.getPriority() != null
                    && (item.getDueInDays() == null || item.getDueInDays() >= 0)
                    && (item.getEstimateHours() == null || item.getEstimateHours().compareTo(BigDecimal.ZERO) > 0)
                    && item.getCategory() != null
                    && isCategoryValidForDepartment(item.getCategory(), departmentId);
            if (!ok) {
                invalid.add(i + 1);
            }
        }
        return invalid;
    }

    public static boolean isCategoryValidForDepartment(TaskCategory cat, UUID departmentId) {
        if (cat == null || !cat.isActive()) {
            return false;
        }
        return cat.getDepartment() == null || cat.getDepartment().getId().equals(departmentId);
    }

    private Department requireActiveDepartment(UUID departmentId) {
        Department dept = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new BadRequestException("DEPARTMENT_NOT_FOUND", "Selected department does not exist."));
        if (!dept.isActive()) {
            throw new BadRequestException("DEPARTMENT_INACTIVE", "Selected department is inactive.");
        }
        return dept;
    }

    private static void checkVersion(Checklist checklist, Long expectedVersion) {
        if (expectedVersion == null || !expectedVersion.equals(checklist.getVersion())) {
            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT",
                    "This checklist was updated elsewhere. Reload the latest version before saving.");
        }
    }

    private static String normalizeName(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 100) {
            throw new BadRequestException("VALIDATION_ERROR", "Checklist name must be between 1 and 100 characters.");
        }
        return trimmed;
    }

    private static String trimNullable(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Map<UUID, Long> toCountMap(List<Object[]> rows) {
        Map<UUID, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return map;
    }

    private ChecklistDetailResponse toDetailResponse(Checklist c) {
        List<UUID> alreadyRunRecruitIds = checklistRunRepository.findRecruitIdsByChecklistId(c.getId());
        List<ChecklistItemResponse> items = c.getItems().stream()
                .sorted(Comparator.comparingInt(ChecklistItem::getSortOrder))
                .map(i -> new ChecklistItemResponse(
                        i.getId(),
                        i.getSortOrder(),
                        i.getTitle(),
                        i.getDescription(),
                        i.getCategory() == null ? null : i.getCategory().getId(),
                        i.getCategory() == null ? null : i.getCategory().getName(),
                        i.getCategory() == null ? null : i.getCategory().getCode(),
                        i.getCategory() != null && i.getCategory().isActive(),
                        i.getCategory() != null && i.getCategory().getDepartment() == null,
                        i.getPriority(),
                        i.getDueInDays(),
                        i.getEstimateHours()
                ))
                .toList();
        return new ChecklistDetailResponse(
                c.getId(),
                c.getDepartment().getId(),
                c.getDepartment().getName(),
                c.getName(),
                c.getDescription(),
                c.getCreationMode(),
                c.isEnabled(),
                alreadyRunRecruitIds.size(),
                alreadyRunRecruitIds,
                c.getVersion(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                items
        );
    }

    private static NotFoundException notFound() {
        return new NotFoundException("CHECKLIST_NOT_FOUND", "Checklist not found.");
    }
}
