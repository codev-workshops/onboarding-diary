package com.codev.diary.reports;

import com.codev.diary.dashboard.RecruitProgressItem;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC queries for reports across users, tasks, issues and feedback tables. */
@Repository
public class ReportQueryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ReportQueryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    public boolean recruitExistsInScope(Long recruitId, Long managerId) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM users WHERE id = :recruitId AND role = 'RECRUIT'");
        MapSqlParameterSource params = new MapSqlParameterSource("recruitId", recruitId);
        if (managerId != null) {
            sql.append(" AND manager_id = :managerId");
            params.addValue("managerId", managerId);
        }
        Long count = jdbc.queryForObject(sql.toString(), params, Long.class);
        return count != null && count > 0;
    }

    public List<RecruitProgressItem> findRecruitProgress(
            Long managerId, Long recruitId, LocalDateTime fromInclusive, LocalDateTime toExclusive, LocalDate today) {
        MapSqlParameterSource params = new MapSqlParameterSource("today", Date.valueOf(today));
        StringBuilder taskDateWhere = new StringBuilder();
        StringBuilder issueDateWhere = new StringBuilder();
        if (fromInclusive != null) {
            taskDateWhere.append(" AND created_at >= :fromTs");
            issueDateWhere.append(" AND created_at >= :fromTs");
            params.addValue("fromTs", fromInclusive);
        }
        if (toExclusive != null) {
            taskDateWhere.append(" AND created_at < :toTs");
            issueDateWhere.append(" AND created_at < :toTs");
            params.addValue("toTs", toExclusive);
        }

        StringBuilder sql = new StringBuilder();
        sql.append("""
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
                    WHERE 1 = 1
                """)
                .append(taskDateWhere)
                .append("""
                    GROUP BY recruit_id
                ) t ON t.recruit_id = u.id
                LEFT JOIN (
                    SELECT reporter_id,
                           COUNT(*) AS open_issues
                    FROM issues
                    WHERE status IN ('OPEN', 'IN_PROGRESS')
                """)
                .append(issueDateWhere)
                .append("""
                    GROUP BY reporter_id
                ) i ON i.reporter_id = u.id
                WHERE u.role = 'RECRUIT'
                """);

        if (managerId != null) {
            sql.append(" AND u.manager_id = :managerId");
            params.addValue("managerId", managerId);
        }
        if (recruitId != null) {
            sql.append(" AND u.id = :recruitId");
            params.addValue("recruitId", recruitId);
        }
        sql.append(" ORDER BY u.full_name ASC, u.id ASC");
        return jdbc.query(sql.toString(), params, ReportQueryRepository::mapRecruitProgress);
    }

    public List<TaskCategoryStatusItem> findTaskCountsByCategoryAndStatus(
            Long managerId, Long recruitId, LocalDateTime fromInclusive, LocalDateTime toExclusive) {
        StringBuilder sql = new StringBuilder("""
                SELECT t.category, t.status, COUNT(*) AS cnt
                FROM tasks t
                JOIN users u ON u.id = t.recruit_id
                WHERE u.role = 'RECRUIT'
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendScopeAndDateFilters(sql, params, "u", "t.recruit_id", "t.created_at", managerId, recruitId, fromInclusive, toExclusive);
        sql.append(" GROUP BY t.category, t.status ORDER BY t.category ASC, t.status ASC");
        return jdbc.query(
                sql.toString(),
                params,
                (rs, rowNum) -> new TaskCategoryStatusItem(
                        rs.getString("category"), rs.getString("status"), rs.getLong("cnt")));
    }

    public List<OpenIssueRow> findOpenIssuesForAging(
            Long managerId, Long recruitId, LocalDateTime fromInclusive, LocalDateTime toExclusive) {
        StringBuilder sql = new StringBuilder("""
                SELECT i.priority, i.created_at
                FROM issues i
                JOIN users u ON u.id = i.reporter_id
                WHERE i.status IN ('OPEN', 'IN_PROGRESS')
                  AND u.role = 'RECRUIT'
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendScopeAndDateFilters(sql, params, "u", "i.reporter_id", "i.created_at", managerId, recruitId, fromInclusive, toExclusive);
        return jdbc.query(
                sql.toString(),
                params,
                (rs, rowNum) -> new OpenIssueRow(
                        rs.getString("priority"),
                        rs.getObject("created_at", LocalDateTime.class).toInstant(ZoneOffset.UTC)));
    }

    public List<FeedbackSummaryItem> findFeedbackSummary(
            Long managerId, Long recruitId, LocalDateTime fromInclusive, LocalDateTime toExclusive) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder joinFilter = new StringBuilder();
        if (fromInclusive != null) {
            joinFilter.append(" AND f.created_at >= :fromTs");
            params.addValue("fromTs", fromInclusive);
        }
        if (toExclusive != null) {
            joinFilter.append(" AND f.created_at < :toTs");
            params.addValue("toTs", toExclusive);
        }

        StringBuilder sql = new StringBuilder();
        sql.append("""
                SELECT u.id AS recruit_id,
                       u.full_name,
                       u.email,
                       COUNT(f.id) AS feedback_count,
                       COUNT(f.rating) AS rated_feedback_count,
                       AVG(CAST(f.rating AS DOUBLE)) AS average_rating
                FROM users u
                LEFT JOIN feedback f ON f.recipient_id = u.id AND f.is_anonymous = FALSE
                """)
                .append(joinFilter)
                .append(" WHERE u.role = 'RECRUIT'");

        if (managerId != null) {
            sql.append(" AND u.manager_id = :managerId");
            params.addValue("managerId", managerId);
        }
        if (recruitId != null) {
            sql.append(" AND u.id = :recruitId");
            params.addValue("recruitId", recruitId);
        }
        sql.append(" GROUP BY u.id, u.full_name, u.email ORDER BY u.full_name ASC, u.id ASC");

        return jdbc.query(sql.toString(), params, (rs, rowNum) -> {
            double avgVal = rs.getDouble("average_rating");
            Double avg = rs.wasNull() ? null : Math.round(avgVal * 100.0) / 100.0;
            return new FeedbackSummaryItem(
                    rs.getLong("recruit_id"),
                    rs.getString("full_name"),
                    rs.getString("email"),
                    rs.getLong("feedback_count"),
                    rs.getLong("rated_feedback_count"),
                    avg);
        });
    }

    private static void appendScopeAndDateFilters(
            StringBuilder sql,
            MapSqlParameterSource params,
            String userAlias,
            String recruitCol,
            String createdAtCol,
            Long managerId,
            Long recruitId,
            LocalDateTime fromInclusive,
            LocalDateTime toExclusive) {
        if (managerId != null) {
            sql.append(" AND ").append(userAlias).append(".manager_id = :managerId");
            params.addValue("managerId", managerId);
        }
        if (recruitId != null) {
            sql.append(" AND ").append(recruitCol).append(" = :recruitId");
            params.addValue("recruitId", recruitId);
        }
        if (fromInclusive != null) {
            sql.append(" AND ").append(createdAtCol).append(" >= :fromTs");
            params.addValue("fromTs", fromInclusive);
        }
        if (toExclusive != null) {
            sql.append(" AND ").append(createdAtCol).append(" < :toTs");
            params.addValue("toTs", toExclusive);
        }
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

    public record OpenIssueRow(String priority, Instant createdAt) {}
}
