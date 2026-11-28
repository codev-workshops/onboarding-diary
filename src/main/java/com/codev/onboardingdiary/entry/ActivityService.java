package com.codev.onboardingdiary.entry;

import com.codev.onboardingdiary.feedback.FeedbackNoteRepository;
import com.codev.onboardingdiary.issue.IssueRepository;
import com.codev.onboardingdiary.note.GeneralNoteRepository;
import com.codev.onboardingdiary.task.TaskRepository;
import com.codev.onboardingdiary.user.User;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** Cross-category queries: recent activity feeds and last-activity dates. */
@Service
public class ActivityService {

    private final TaskRepository tasks;
    private final IssueRepository issues;
    private final FeedbackNoteRepository feedback;
    private final GeneralNoteRepository notes;

    public ActivityService(TaskRepository tasks, IssueRepository issues, FeedbackNoteRepository feedback,
                           GeneralNoteRepository notes) {
        this.tasks = tasks;
        this.issues = issues;
        this.feedback = feedback;
        this.notes = notes;
    }

    public List<ActivityItem> recent(Collection<Long> recruitIds, Map<Long, String> names, LocalDate today,
                                     int limit) {
        if (recruitIds.isEmpty()) {
            return List.of();
        }
        PageRequest top = PageRequest.of(0, limit);
        List<ActivityItem> items = new ArrayList<>();
        tasks.findRecent(recruitIds, today, top).forEach(t -> items.add(new ActivityItem("TASK", t.getId(),
                t.getRecruit().getId(), names.get(t.getRecruit().getId()), t.getTitle(), t.getTaskDate(),
                t.getStatus().name(), t.getCreatedAt())));
        issues.findRecent(recruitIds, top).forEach(i -> items.add(new ActivityItem("ISSUE", i.getId(),
                i.getRecruit().getId(), names.get(i.getRecruit().getId()), i.getTitle(), i.getIssueDate(),
                i.getStatus().name() + " · " + i.getSeverity().name(), i.getCreatedAt())));
        feedback.findRecent(recruitIds, top).forEach(f -> items.add(new ActivityItem("FEEDBACK", f.getId(),
                f.getRecruit().getId(), names.get(f.getRecruit().getId()),
                excerpt(f.getContent()) + " — " + f.getAuthor().getFullName(), f.getFeedbackDate(),
                f.getSentiment().name(), f.getCreatedAt())));
        notes.findRecent(recruitIds, top).forEach(n -> items.add(new ActivityItem("NOTE", n.getId(),
                n.getRecruit().getId(), names.get(n.getRecruit().getId()), n.getTitle(), n.getNoteDate(),
                n.isPinned() ? "PINNED" : null, n.getCreatedAt())));
        return items.stream()
                .sorted(Comparator.comparing(ActivityItem::date).thenComparing(ActivityItem::createdAt).reversed())
                .limit(limit)
                .toList();
    }

    /** Most recent entry date (not in the future) across all categories, or null if the recruit has no entries. */
    public LocalDate lastActivity(Long recruitId, LocalDate today) {
        return Stream.of(tasks.lastEntryDate(recruitId, today), issues.lastEntryDate(recruitId),
                        feedback.lastEntryDate(recruitId), notes.lastEntryDate(recruitId))
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    /** {@link #lastActivity} for many recruits in four grouped queries; recruits without entries are absent. */
    public Map<Long, LocalDate> lastActivities(Collection<Long> recruitIds, LocalDate today) {
        Map<Long, LocalDate> latest = new java.util.HashMap<>();
        if (recruitIds.isEmpty()) {
            return latest;
        }
        Stream.of(tasks.lastEntryDates(recruitIds, today), issues.lastEntryDates(recruitIds),
                        feedback.lastEntryDates(recruitIds), notes.lastEntryDates(recruitIds))
                .flatMap(List::stream)
                .filter(row -> row[1] != null)
                .forEach(row -> latest.merge((Long) row[0], (LocalDate) row[1],
                        (a, b) -> a.isAfter(b) ? a : b));
        return latest;
    }

    public static Integer onboardingDay(User recruit, LocalDate today) {
        if (recruit.getStartDate() == null || recruit.getStartDate().isAfter(today)) {
            return null;
        }
        return (int) (today.toEpochDay() - recruit.getStartDate().toEpochDay()) + 1;
    }

    /** Number of Monday-Friday days after {@code since} up to and including {@code today}. */
    public static int workingDaysSince(LocalDate since, LocalDate today) {
        int count = 0;
        for (LocalDate d = since.plusDays(1); !d.isAfter(today); d = d.plusDays(1)) {
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) {
                count++;
            }
        }
        return count;
    }

    private static String excerpt(String text) {
        String oneLine = text.replaceAll("\\s+", " ");
        return oneLine.length() > 80 ? oneLine.substring(0, 77) + "..." : oneLine;
    }
}
