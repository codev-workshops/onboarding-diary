package com.onboardingdiary.dto;

import com.onboardingdiary.domain.TaskStatus;
import java.util.List;

/** Task Board (US-64): one column per status, each capped at the requested size; {@code total} counts all matches. */
public record TaskBoardResponse(List<Column> columns) {

    public record Column(TaskStatus status, long total, List<TaskResponse> tasks) {
    }
}
