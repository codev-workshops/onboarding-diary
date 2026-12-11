package com.codev.diary.issues;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IssueStatusTest {

    @Test
    void allowedTransitionsFollowG6() {
        assertThat(IssueStatus.OPEN.canTransitionTo(IssueStatus.IN_PROGRESS)).isTrue();
        assertThat(IssueStatus.IN_PROGRESS.canTransitionTo(IssueStatus.RESOLVED)).isTrue();
        assertThat(IssueStatus.RESOLVED.canTransitionTo(IssueStatus.CLOSED)).isTrue();
        assertThat(IssueStatus.RESOLVED.canTransitionTo(IssueStatus.OPEN)).isTrue();
    }

    @Test
    void disallowedTransitionsAreRejected() {
        assertThat(IssueStatus.OPEN.canTransitionTo(null)).isFalse();
        assertThat(IssueStatus.OPEN.canTransitionTo(IssueStatus.OPEN)).isFalse();
        assertThat(IssueStatus.OPEN.canTransitionTo(IssueStatus.RESOLVED)).isFalse();
        assertThat(IssueStatus.OPEN.canTransitionTo(IssueStatus.CLOSED)).isFalse();

        assertThat(IssueStatus.IN_PROGRESS.canTransitionTo(IssueStatus.OPEN)).isFalse();
        assertThat(IssueStatus.IN_PROGRESS.canTransitionTo(IssueStatus.IN_PROGRESS)).isFalse();
        assertThat(IssueStatus.IN_PROGRESS.canTransitionTo(IssueStatus.CLOSED)).isFalse();

        assertThat(IssueStatus.RESOLVED.canTransitionTo(IssueStatus.IN_PROGRESS)).isFalse();
        assertThat(IssueStatus.RESOLVED.canTransitionTo(IssueStatus.RESOLVED)).isFalse();

        for (IssueStatus target : IssueStatus.values()) {
            assertThat(IssueStatus.CLOSED.canTransitionTo(target)).isFalse();
        }
    }
}
