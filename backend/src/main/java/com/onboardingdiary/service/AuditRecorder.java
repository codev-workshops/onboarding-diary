package com.onboardingdiary.service;

import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.AuditEvent;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the append-only field-level history of diary records (US-62).
 * Hibernate-independent: services snapshot the user-visible fields before and after a change and pass both here,
 * inside the transaction that makes the change. {@code draft} marks rows written while the record is a draft or
 * private note; only the record's creator sees those.
 */
@Component
@RequiredArgsConstructor
public class AuditRecorder {

    public static final String CREATED = "Created";
    public static final String STATUS = "Status";
    public static final String COMMENT = "Comment";
    public static final String LINKED_ISSUE = "Linked issue";
    public static final String LINKED_TASK = "Linked task";
    public static final String TIME_ENTRY = "Time entry";
    public static final String DUE_DATE = "Due date";
    public static final String ESTIMATE = "Estimate (h)";

    /** Status labels of drafts and private notes (see {@link #label}). */
    private static final Set<String> UNPUBLISHED_LABELS = Set.of("Draft", "Private");

    private final EntityManager entityManager;
    private final UserRepository userRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void created(DiaryEntityType type, UUID entityId, UUID actorId, boolean draft, String title) {
        record(type, entityId, actorId, draft, CREATED, null, title);
    }

    /**
     * One row per field whose value differs between the two snapshots. {@code draft} is the record's state after the
     * change. Edits saved together with publishing stay private, since their old values were never visible; only
     * the status row of the publish itself is public.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void changes(DiaryEntityType type, UUID entityId, UUID actorId, boolean draft,
                        Map<String, String> before, Map<String, String> after) {
        Instant now = clock.instant();
        boolean wasDraft = UNPUBLISHED_LABELS.contains(before.get(STATUS));
        after.forEach((field, newValue) -> {
            String oldValue = before.get(field);
            if (!Objects.equals(oldValue, newValue)) {
                boolean rowDraft = STATUS.equals(field) ? draft : draft || wasDraft;
                save(type, entityId, actorId, rowDraft, field, oldValue, newValue, now);
            }
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(DiaryEntityType type, UUID entityId, UUID actorId, boolean draft,
                       String field, String oldValue, String newValue) {
        save(type, entityId, actorId, draft, field, oldValue, newValue, clock.instant());
    }

    private void save(DiaryEntityType type, UUID entityId, UUID actorId, boolean draft,
                      String field, String oldValue, String newValue, Instant at) {
        AuditEvent event = new AuditEvent();
        event.setId(UUID.randomUUID());
        event.setEntityType(type);
        event.setEntityId(entityId);
        User actor = userRepository.getReferenceById(actorId);
        event.setActor(actor);
        // The role at the time of the action: a later role change must not re-attribute history.
        event.setActorRole(actor.getRole());
        event.setOccurredAt(at);
        event.setField(field);
        event.setOldValue(oldValue);
        event.setNewValue(newValue);
        event.setDraft(draft);
        entityManager.persist(event);
    }

    // ---- snapshots of the fields users see and change ----

    public static Map<String, String> snapshot(Task task) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(STATUS, label(task.getStatus()));
        fields.put("Title", task.getTitle());
        fields.put("Description", task.getDescription());
        fields.put("Category", categoryLabel(task.getCategory()));
        fields.put("Priority", label(task.getPriority()));
        fields.put("Entry date", Objects.toString(task.getEntryDate(), null));
        fields.put(DUE_DATE, Objects.toString(task.getDueDate(), null));
        fields.put(ESTIMATE, task.getEstimateHours() == null ? null
                : task.getEstimateHours().stripTrailingZeros().toPlainString());
        fields.put("Tags", task.getTags() == null || task.getTags().isEmpty() ? null
                : task.getTags().stream().sorted().collect(Collectors.joining(", ")));
        return fields;
    }

    /** A department category is named with its department, so it differs from a same-named global one. */
    private static String categoryLabel(TaskCategory category) {
        if (category == null) {
            return null;
        }
        return category.getDepartment() == null ? category.getName()
                : category.getName() + " (" + category.getDepartment().getName() + ")";
    }

    public static Map<String, String> snapshot(Issue issue) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(STATUS, label(issue.getStatus()));
        fields.put("Title", issue.getTitle());
        fields.put("Description", issue.getDescription());
        fields.put("Severity", label(issue.getSeverity()));
        fields.put("Resolution notes", issue.getResolutionNotes());
        fields.put("Tags", issue.getTags() == null || issue.getTags().isEmpty() ? null
                : issue.getTags().stream().sorted().collect(Collectors.joining(", ")));
        fields.put("Entry date", Objects.toString(issue.getEntryDate(), null));
        return fields;
    }

    public static Map<String, String> snapshot(Feedback feedback) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(STATUS, label(feedback.getStatus()));
        fields.put("Subject", feedback.getSubject());
        fields.put("Type", label(feedback.getType()));
        fields.put("Details", feedback.getDetails());
        fields.put("Entry date", Objects.toString(feedback.getEntryDate(), null));
        return fields;
    }

    public static Map<String, String> snapshot(AdditionalNote note) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(STATUS, label(note.getStatus()));
        fields.put("Title", note.getTitle());
        fields.put("Content", note.getContent());
        fields.put("Tags", note.getTags() == null || note.getTags().isEmpty() ? null
                : note.getTags().stream().sorted().collect(Collectors.joining(", ")));
        fields.put("Entry date", Objects.toString(note.getEntryDate(), null));
        return fields;
    }

    /** User-facing label of an enum value, matching the UI chips ("To Do", "In Progress", "Shared"). */
    static String label(Enum<?> value) {
        if (value == null) {
            return null;
        }
        return switch (value.name()) {
            case "TODO" -> "To Do";
            case "SHARED_WITH_MANAGER" -> "Shared";
            default -> java.util.Arrays.stream(value.name().split("_"))
                    .map(word -> word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT))
                    .collect(Collectors.joining(" "));
        };
    }
}
