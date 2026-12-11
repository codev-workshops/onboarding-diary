package com.codev.diary.dashboard;

import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.users.UserRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private final DashboardQueryRepository repository;
    private final UserRepository userRepository;

    public DashboardService(DashboardQueryRepository repository, UserRepository userRepository) {
        this.repository = repository;
        this.userRepository = userRepository;
    }

    public DashboardSummaryResponse getSummary(AuthenticatedUser caller) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        if (caller.isAdmin()) {
            DashboardQueryRepository.TaskMetrics taskMetrics = repository.fetchTaskMetrics(List.of(), true, today);
            long openIssues = repository.countOpenIssues(List.of(), true);
            long feedbackCount = repository.countFeedback(caller.id(), List.of(), true);
            long notesCount = repository.countNotes(caller.id(), List.of(), true);
            long activeRecruits = repository.countActiveUsersByRole("RECRUIT", null);
            long activeManagers = repository.countActiveUsersByRole("MANAGER", null);
            return new DashboardSummaryResponse(
                    caller.role(),
                    taskMetrics.statusCounts(),
                    taskMetrics.overdueTasks(),
                    openIssues,
                    feedbackCount,
                    notesCount,
                    activeRecruits,
                    activeManagers);
        }

        if (caller.isManager()) {
            List<Long> teamRecruitIds = userRepository.findIdsByManagerId(caller.id());
            DashboardQueryRepository.TaskMetrics taskMetrics =
                    repository.fetchTaskMetrics(teamRecruitIds, false, today);
            long openIssues = repository.countOpenIssues(teamRecruitIds, false);
            long feedbackCount = repository.countFeedback(caller.id(), teamRecruitIds, false);
            long notesCount = repository.countNotes(caller.id(), teamRecruitIds, false);
            long activeRecruits = repository.countActiveUsersByRole("RECRUIT", caller.id());
            return new DashboardSummaryResponse(
                    caller.role(),
                    taskMetrics.statusCounts(),
                    taskMetrics.overdueTasks(),
                    openIssues,
                    feedbackCount,
                    notesCount,
                    activeRecruits,
                    null);
        }

        List<Long> ownIds = List.of(caller.id());
        DashboardQueryRepository.TaskMetrics taskMetrics = repository.fetchTaskMetrics(ownIds, false, today);
        long openIssues = repository.countOpenIssues(ownIds, false);
        long feedbackCount = repository.countFeedback(caller.id(), List.of(), false);
        long notesCount = repository.countNotes(caller.id(), List.of(), false);
        return new DashboardSummaryResponse(
                caller.role(),
                taskMetrics.statusCounts(),
                taskMetrics.overdueTasks(),
                openIssues,
                feedbackCount,
                notesCount,
                null,
                null);
    }

    public DashboardRecruitsResponse getRecruits(AuthenticatedUser caller) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Long managerFilter = caller.isManager() ? caller.id() : null;
        return new DashboardRecruitsResponse(repository.findRecruitProgress(managerFilter, today));
    }
}
