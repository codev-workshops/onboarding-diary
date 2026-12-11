package com.codev.diary.tasks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.codev.diary.common.InvalidTransitionException;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TaskStatusTest {

    @ParameterizedTest
    @CsvSource({
        "TODO,IN_PROGRESS,true",
        "TODO,BLOCKED,true",
        "TODO,DONE,false",
        "TODO,TODO,false",
        "IN_PROGRESS,DONE,true",
        "IN_PROGRESS,BLOCKED,true",
        "IN_PROGRESS,TODO,false",
        "IN_PROGRESS,IN_PROGRESS,false",
        "BLOCKED,IN_PROGRESS,true",
        "BLOCKED,TODO,false",
        "BLOCKED,DONE,false",
        "BLOCKED,BLOCKED,false",
        "DONE,IN_PROGRESS,true",
        "DONE,TODO,false",
        "DONE,BLOCKED,false",
        "DONE,DONE,false"
    })
    void transitionMatrixMatchesG5(TaskStatus from, TaskStatus to, boolean allowed) {
        assertThat(from.canTransitionTo(to)).isEqualTo(allowed);
    }

    @Test
    void transitionToSetsAndClearsCompletedAt() {
        Task task = new Task(1L, 1L, "Read handbook", null, TaskCategory.ORIENTATION, LocalDate.of(2026, 12, 1));
        Instant doneAt = Instant.parse("2026-12-10T12:00:00Z");

        task.transitionTo(TaskStatus.IN_PROGRESS, doneAt);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.IN_PROGRESS);
        assertThat(task.getCompletedAt()).isNull();

        task.transitionTo(TaskStatus.DONE, doneAt);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(task.getCompletedAt()).isEqualTo(doneAt);

        task.transitionTo(TaskStatus.IN_PROGRESS, doneAt.plusSeconds(60));
        assertThat(task.getStatus()).isEqualTo(TaskStatus.IN_PROGRESS);
        assertThat(task.getCompletedAt()).isNull();

        assertThatThrownBy(() -> task.transitionTo(TaskStatus.TODO, doneAt))
                .isInstanceOf(InvalidTransitionException.class)
                .hasMessageContaining("IN_PROGRESS")
                .hasMessageContaining("TODO");
    }

    @Test
    void overdueRequiresPastDueDateAndNotDone() {
        LocalDate today = LocalDate.of(2026, 12, 11);
        Task noDueDate = new Task(1L, 1L, "No due", null, TaskCategory.OTHER, null);
        Task dueToday = new Task(1L, 1L, "Today", null, TaskCategory.OTHER, today);
        Task dueFuture = new Task(1L, 1L, "Future", null, TaskCategory.OTHER, today.plusDays(1));
        Task pastDue = new Task(1L, 1L, "Past", null, TaskCategory.OTHER, today.minusDays(1));

        assertThat(noDueDate.isOverdue(today)).isFalse();
        assertThat(dueToday.isOverdue(today)).isFalse();
        assertThat(dueFuture.isOverdue(today)).isFalse();
        assertThat(pastDue.isOverdue(today)).isTrue();

        pastDue.transitionTo(TaskStatus.IN_PROGRESS, Instant.now());
        assertThat(pastDue.isOverdue(today)).isTrue();

        pastDue.transitionTo(TaskStatus.DONE, Instant.now());
        assertThat(pastDue.isOverdue(today)).isFalse();
    }
}
