package com.onboardingdiary.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StateMachineTest {

    @Test
    void taskStatusEnforcesDirectedTransitions() {
        assertThat(TaskStatus.DRAFT.canTransitionTo(TaskStatus.TODO)).isTrue();
        assertThat(TaskStatus.DRAFT.canTransitionTo(TaskStatus.IN_PROGRESS)).isFalse();
        assertThat(TaskStatus.DRAFT.canTransitionTo(TaskStatus.COMPLETED)).isFalse();

        assertThat(TaskStatus.TODO.canTransitionTo(TaskStatus.IN_PROGRESS)).isTrue();
        assertThat(TaskStatus.TODO.canTransitionTo(TaskStatus.DRAFT)).isFalse();
        assertThat(TaskStatus.TODO.canTransitionTo(TaskStatus.COMPLETED)).isFalse();

        assertThat(TaskStatus.IN_PROGRESS.canTransitionTo(TaskStatus.COMPLETED)).isTrue();
        assertThat(TaskStatus.IN_PROGRESS.canTransitionTo(TaskStatus.TODO)).isFalse();
        assertThat(TaskStatus.IN_PROGRESS.canTransitionTo(TaskStatus.DRAFT)).isFalse();

        assertThat(TaskStatus.COMPLETED.isTerminal()).isTrue();
        assertThat(TaskStatus.COMPLETED.canTransitionTo(TaskStatus.IN_PROGRESS)).isFalse();
        assertThat(TaskStatus.COMPLETED.canTransitionTo(TaskStatus.TODO)).isFalse();
        assertThat(TaskStatus.COMPLETED.canTransitionTo(TaskStatus.DRAFT)).isFalse();
    }

    @Test
    void issueStatusEnforcesDirectedTransitions() {
        assertThat(IssueStatus.DRAFT.canTransitionTo(IssueStatus.OPEN)).isTrue();
        assertThat(IssueStatus.DRAFT.canTransitionTo(IssueStatus.IN_PROGRESS)).isFalse();
        assertThat(IssueStatus.DRAFT.canTransitionTo(IssueStatus.RESOLVED)).isFalse();

        assertThat(IssueStatus.OPEN.canTransitionTo(IssueStatus.IN_PROGRESS)).isTrue();
        assertThat(IssueStatus.OPEN.canTransitionTo(IssueStatus.RESOLVED)).isTrue();
        assertThat(IssueStatus.OPEN.canTransitionTo(IssueStatus.DRAFT)).isFalse();

        assertThat(IssueStatus.IN_PROGRESS.canTransitionTo(IssueStatus.RESOLVED)).isTrue();
        assertThat(IssueStatus.IN_PROGRESS.canTransitionTo(IssueStatus.OPEN)).isFalse();

        assertThat(IssueStatus.RESOLVED.isTerminal()).isTrue();
        assertThat(IssueStatus.RESOLVED.canTransitionTo(IssueStatus.OPEN)).isFalse();
        assertThat(IssueStatus.RESOLVED.canTransitionTo(IssueStatus.IN_PROGRESS)).isFalse();
    }

    @Test
    void feedbackStatusEnforcesOneWayTransitions() {
        assertThat(FeedbackStatus.DRAFT.canTransitionTo(FeedbackStatus.SUBMITTED)).isTrue();
        assertThat(FeedbackStatus.DRAFT.canTransitionTo(FeedbackStatus.CLOSED)).isFalse();

        assertThat(FeedbackStatus.SUBMITTED.canTransitionTo(FeedbackStatus.CLOSED)).isTrue();
        assertThat(FeedbackStatus.SUBMITTED.canTransitionTo(FeedbackStatus.DRAFT)).isFalse();

        assertThat(FeedbackStatus.CLOSED.isTerminal()).isTrue();
        assertThat(FeedbackStatus.CLOSED.canTransitionTo(FeedbackStatus.SUBMITTED)).isFalse();
    }

    @Test
    void noteStatusEnforcesOneWayTransitions() {
        assertThat(NoteStatus.PRIVATE.canTransitionTo(NoteStatus.SHARED_WITH_MANAGER)).isTrue();
        assertThat(NoteStatus.PRIVATE.canTransitionTo(NoteStatus.CLOSED)).isFalse();

        assertThat(NoteStatus.SHARED_WITH_MANAGER.canTransitionTo(NoteStatus.CLOSED)).isTrue();
        assertThat(NoteStatus.SHARED_WITH_MANAGER.canTransitionTo(NoteStatus.PRIVATE)).isFalse();

        assertThat(NoteStatus.CLOSED.isTerminal()).isTrue();
        assertThat(NoteStatus.CLOSED.canTransitionTo(NoteStatus.SHARED_WITH_MANAGER)).isFalse();
    }
}
