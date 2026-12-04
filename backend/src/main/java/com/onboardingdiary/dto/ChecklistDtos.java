package com.onboardingdiary.dto;

import com.onboardingdiary.domain.ChecklistCreationMode;
import com.onboardingdiary.domain.TaskPriority;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ChecklistDtos {

    private ChecklistDtos() {
    }

    public record ChecklistItemRequest(
            int sortOrder,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            UUID categoryId,
            @NotNull TaskPriority priority,
            @Min(0) Integer dueInDays,
            @DecimalMin("0.01") @Digits(integer = 4, fraction = 2) BigDecimal estimateHours
    ) {
    }

    public record CreateChecklistRequest(
            @NotNull UUID departmentId,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 1000) String description,
            @NotNull ChecklistCreationMode creationMode,
            Boolean enabled,
            @Valid List<ChecklistItemRequest> items
    ) {
    }

    public record UpdateChecklistRequest(
            @NotNull UUID departmentId,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 1000) String description,
            @NotNull ChecklistCreationMode creationMode,
            boolean enabled,
            @NotNull Long version,
            @Valid List<ChecklistItemRequest> items
    ) {
    }

    public record SetChecklistEnabledRequest(
            boolean enabled,
            @NotNull Long version
    ) {
    }

    public record DuplicateChecklistRequest(
            @NotNull UUID departmentId,
            @Size(max = 100) String name,
            boolean createMissingCategories
    ) {
    }

    public record ManualRunRequest(
            @NotNull UUID recruitId,
            Long version
    ) {
    }

    public record ChecklistItemResponse(
            UUID id,
            int sortOrder,
            String title,
            String description,
            UUID categoryId,
            String categoryName,
            String categoryCode,
            boolean categoryActive,
            boolean categoryGlobal,
            TaskPriority priority,
            Integer dueInDays,
            BigDecimal estimateHours
    ) {
    }

    public record ChecklistSummaryResponse(
            UUID id,
            UUID departmentId,
            String departmentName,
            String name,
            String description,
            ChecklistCreationMode creationMode,
            boolean enabled,
            long rowCount,
            long runCount,
            Long version,
            Instant updatedAt
    ) {
    }

    public record ChecklistDetailResponse(
            UUID id,
            UUID departmentId,
            String departmentName,
            String name,
            String description,
            ChecklistCreationMode creationMode,
            boolean enabled,
            long runCount,
            List<UUID> alreadyRunRecruitIds,
            Long version,
            Instant createdAt,
            Instant updatedAt,
            List<ChecklistItemResponse> items
    ) {
    }

    public record ChecklistProgressDto(
            UUID runId,
            UUID checklistId,
            String checklistName,
            UUID recruitId,
            String recruitName,
            ChecklistCreationMode mode,
            String generatedByName,
            Instant generatedAt,
            long totalTasks,
            long completedTasks,
            BigDecimal totalEstimateHours,
            BigDecimal completedEstimateHours,
            BigDecimal loggedHours,
            long overdueTasks
    ) {
    }
}
