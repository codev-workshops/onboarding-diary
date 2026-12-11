package com.codev.diary.dashboard;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC queries for dashboard metrics across users, tasks, issues, feedback and notes tables. */
@Repository
public class DashboardQueryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public DashboardQueryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    public TaskMetrics fetchTaskMetrics(Collection<Long> recruitIds, boolean allRecruits, LocalDate today) {
        if (!allRecruits && recruitIds.isEmpty()) {
            return TaskMetrics.ZERO;
        }
        StringBuilder sql = new StringBuilder("""
                SELECT COALESCE(SUM(CASE WHEN status = 'TODO' THEN 1 ELSE 0 END), 0) AS todo_cnt,
                       COALESCE(SUM(CASE WHEN status = 'IN_PROGRESS' THEN 1 ELSE 0 END), 0) AS in_progress_cnt,
                       COALESCE(SUM(CASE WHEN status = 'BLOCKED' THEN 1 ELSE 0 END), 0) AS blocked_cnt,
                       COALESCE(SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END), 0) AS done_cnt,
                       COUNT(*) AS total_cnt,
                       COALESCE(SUM(CASE WHEN due_date < :today AND status <> 'DONE' THEN 1 ELSE 0 END), 0) AS overdue_cnt
                FROM tasks
                """);
        MapSqlParameterSource params = new MapSqlParameterSource("today", Date.valueOf(today));
        if (!allRecruits) {
            sql.append(" WHERE recruit_id IN (:recruitIds)");
            params.addValue("recruitIds", recruitIds);
        }
        return jdbc.queryForObject(sql.toString(), params, (rs, rowNum) -> {
            TaskStatusCounts statusCounts = new TaskStatusCounts(
                    rs.getLong("todo_cnt"),
                    rs.getLong("in_progress_cnt"),
                    rs.getLong("blocked_cnt"),
                    rs.getLong("done_cnt"),
                    rs.getLong("total_cnt"));
            return new TaskMetrics(statusCounts, rs.getLong("overdue_cnt"));
        });
    }

    public long countOpenIssues(Collection<Long> recruitIds, boolean allRecruits) {
        if (!allRecruits && recruitIds.isEmpty()) {
            return 0L;
        }
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM issues WHERE status IN ('OPEN', 'IN_PROGRESS')");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (!allRecruits) {
            sql.append(" AND reporter_id IN (:recruitIds)");
            params.addValue("recruitIds", recruitIds);
        }
        return queryLong(sql.toString(), params);
    }

    public long countFeedback(Long callerId, Collection<Long> teamRecruitIds, boolean allUsers) {
        if (allUsers) {
            return queryLong("SELECT COUNT(*) FROM feedback", new MapSqlParameterSource());
        }
        if (teamRecruitIds.isEmpty()) {
            return queryLong(
                    "SELECT COUNT(*) FROM feedback WHERE author_id = :callerId OR recipient_id = :callerId",
                    new MapSqlParameterSource("callerId", callerId));
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("callerId", callerId)
                .addValue("teamIds", teamRecruitIds);
        return queryLong(
                """
                SELECT COUNT(*) FROM feedback
                WHERE author_id = :callerId
                   OR recipient_id = :callerId
                   OR author_id IN (:teamIds)
                   OR recipient_id IN (:teamIds)
                """,
                params);
    }

    public long countNotes(Long callerId, Collection<Long> teamRecruitIds, boolean isAdmin) {
        MapSqlParameterSource params = new MapSqlParameterSource("callerId", callerId);
        if (isAdmin) {
            return queryLong(
                    "SELECT COUNT(*) FROM notes WHERE author_id = :callerId OR is_private = FALSE", params);
        }
        if (teamRecruitIds.isEmpty()) {
            return queryLong("SELECT COUNT(*) FROM notes WHERE author_id = :callerId", params);
        }
        params.addValue("teamIds", teamRecruitIds);
        return queryLong(
                """
                SELECT COUNT(*) FROM notes
                WHERE author_id = :callerId
                   OR (is_private = FALSE AND author_id IN (:teamIds))
                """,
                params);
    }

    public long countActiveUsersByRole(String role, Long managerId) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM users WHERE role = :role AND active = TRUE");
        MapSqlParameterSource params = new MapSqlParameterSource("role", role);
        if (managerId != null) {
            sql.append(" AND manager_id = :managerId");
            params.addValue("managerId", managerId);
        }
        return queryLong(sql.toString(), params);
    }

    public List<RecruitProgressItem> findRecruitProgress(Long managerId, LocalDate today) {
        StringBuilder sql = new StringBuilder("""
                SELECT u.id AS recruit_id,
                       u.full_name,
                       u.email,
                       u.manager_id,
                       m.full_name AS manager_name,
                       u.start_date,
                       u.active,
                       COALESCE(t.tasks_done, 0) AS tasks_done,
                       COALESCE(t.tasks_total, 0) AS tasks_total,
                       COALESCE(t.overdue_tasks, 0) AS overdue_tasks,
                       COALESCE(i.open_issues, 0) AS open_issues
                FROM users u
                LEFT JOIN users m ON m.id = u.manager_id
                LEFT JOIN (
                    SELECT recruit_id,
                           COUNT(*) AS tasks_total,
                           SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS tasks_done,
                           SUM(CASE WHEN due_date < :today AND status <> 'DONE' THEN 1 ELSE 0 END) AS overdue_tasks
                    FROM tasks
                    GROUP BY recruit_id
                ) t ON t.recruit_id = u.id
                LEFT JOIN (
                    SELECT reporter_id,
                           COUNT(*) AS open_issues
                    FROM issues
                    WHERE status IN ('OPEN', 'IN_PROGRESS')
                    GROUP BY reporter_id
                ) i ON i.reporter_id = u.id
                WHERE u.role = 'RECRUIT'
                """);
        MapSqlParameterSource params = new MapSqlParameterSource("today", Date.valueOf(today));
        if (managerId != null) {
            sql.append(" AND u.manager_id = :managerId");
            params.addValue("managerId", managerId);
        }
        sql.append(" ORDER BY u.full_name ASC, u.id ASC");
        return jdbc.query(sql.toString(), params, DashboardQueryRepository::mapRecruitProgress);
    }

    private long queryLong(String sql, MapSqlParameterSource params) {
        Long value = jdbc.queryForObject(sql, params, Long.class);
        return value != null ? value : 0L;
    }

    private static RecruitProgressItem mapRecruitProgress(ResultSet rs, int rowNum) throws SQLException {
        long managerIdVal = rs.getLong("manager_id");
        Long managerId = rs.wasNull() ? null : managerIdVal;
        Date startDateSql = rs.getDate("start_date");
        LocalDate startDate = startDateSql != null ? startDateSql.toLocalDate() : null;
        long tasksDone = rs.getLong("tasks_done");
        long tasksTotal = rs.getLong("tasks_total");
        return new RecruitProgressItem(
                rs.getLong("recruit_id"),
                rs.getString("full_name"),
                rs.getString("email"),
                managerId,
                rs.getString("manager_name"),
                startDate,
                rs.getBoolean("active"),
                tasksDone,
                tasksTotal,
                RecruitProgressItem.calculateCompletionPercent(tasksDone, tasksTotal),
                rs.getLong("overdue_tasks"),
                rs.getLong("open_issues"));
    }

    public record TaskMetrics(TaskStatusCounts statusCounts, long overdueTasks) {
        static final TaskMetrics ZERO = new TaskMetrics(TaskStatusCounts.zero(), 0L);
    }
}
