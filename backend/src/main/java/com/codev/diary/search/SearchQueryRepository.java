package com.codev.diary.search;

import com.codev.diary.security.AuthenticatedUser;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Native SQL queries via {@link JdbcClient} enforcing role scoping, G9 note privacy, and anonymous feedback safety. */
@Repository
public class SearchQueryRepository {

    private final JdbcClient jdbcClient;

    public SearchQueryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public SearchSlice searchTasks(
            AuthenticatedUser caller, String likePattern, LocalDateTime fromTs, LocalDateTime toTs, int limit) {
        Map<String, Object> params = baseParams(likePattern, limit);
        StringBuilder where = new StringBuilder(
                " WHERE (LOWER(t.title) LIKE :pattern ESCAPE '\\' OR LOWER(COALESCE(t.description, '')) LIKE :pattern ESCAPE '\\')");
        appendTimestampFilter(where, params, "t.created_at", fromTs, toTs);
        switch (caller.role()) {
            case RECRUIT -> {
                where.append(" AND t.recruit_id = :callerId");
                params.put("callerId", caller.id());
            }
            case MANAGER -> {
                where.append(" AND EXISTS (SELECT 1 FROM users u WHERE u.id = t.recruit_id AND u.manager_id = :callerId)");
                params.put("callerId", caller.id());
            }
            case ADMIN -> {
                // Admin sees all tasks.
            }
        }

        long total = queryCount("SELECT COUNT(*) FROM tasks t" + where, params);
        List<RawHit> hits = total == 0
                ? List.of()
                : jdbcClient
                        .sql("SELECT t.id, t.title, t.description, t.status, t.category, t.created_at FROM tasks t"
                                + where
                                + " ORDER BY t.created_at DESC, t.id DESC LIMIT :limit")
                        .params(params)
                        .query((rs, rowNum) -> new RawHit(
                                rs.getLong("id"),
                                rs.getString("title"),
                                rs.getString("description"),
                                toInstant(rs.getTimestamp("created_at")),
                                rs.getString("status") + " · " + rs.getString("category")))
                        .list();
        return new SearchSlice(total, hits);
    }

    public SearchSlice searchIssues(
            AuthenticatedUser caller, String likePattern, LocalDateTime fromTs, LocalDateTime toTs, int limit) {
        Map<String, Object> params = baseParams(likePattern, limit);
        StringBuilder where = new StringBuilder(
                " WHERE (LOWER(i.title) LIKE :pattern ESCAPE '\\' OR LOWER(i.description) LIKE :pattern ESCAPE '\\')");
        appendTimestampFilter(where, params, "i.created_at", fromTs, toTs);
        switch (caller.role()) {
            case RECRUIT -> {
                where.append(" AND i.reporter_id = :callerId");
                params.put("callerId", caller.id());
            }
            case MANAGER -> {
                where.append(
                        " AND (i.assignee_id = :callerId OR EXISTS (SELECT 1 FROM users u WHERE u.id = i.reporter_id AND u.manager_id = :callerId))");
                params.put("callerId", caller.id());
            }
            case ADMIN -> {
                // Admin sees all issues.
            }
        }

        long total = queryCount("SELECT COUNT(*) FROM issues i" + where, params);
        List<RawHit> hits = total == 0
                ? List.of()
                : jdbcClient
                        .sql("SELECT i.id, i.title, i.description, i.status, i.priority, i.created_at FROM issues i"
                                + where
                                + " ORDER BY i.created_at DESC, i.id DESC LIMIT :limit")
                        .params(params)
                        .query((rs, rowNum) -> new RawHit(
                                rs.getLong("id"),
                                rs.getString("title"),
                                rs.getString("description"),
                                toInstant(rs.getTimestamp("created_at")),
                                rs.getString("status") + " · " + rs.getString("priority")))
                        .list();
        return new SearchSlice(total, hits);
    }

    public SearchSlice searchFeedback(
            AuthenticatedUser caller, String likePattern, LocalDateTime fromTs, LocalDateTime toTs, int limit) {
        Map<String, Object> params = baseParams(likePattern, limit);
        StringBuilder where = new StringBuilder(" WHERE LOWER(f.body) LIKE :pattern ESCAPE '\\'");
        appendTimestampFilter(where, params, "f.created_at", fromTs, toTs);
        boolean hasAnonymous = hasAnonymousColumn();
        switch (caller.role()) {
            case RECRUIT, MANAGER -> {
                where.append(" AND (f.author_id = :callerId OR f.recipient_id = :callerId)");
                params.put("callerId", caller.id());
                if (hasAnonymous) {
                    where.append(" AND (f.is_anonymous = FALSE OR f.author_id = :callerId)");
                }
            }
            case ADMIN -> {
                if (hasAnonymous) {
                    where.append(" AND f.is_anonymous = FALSE");
                }
            }
        }

        long total = queryCount("SELECT COUNT(*) FROM feedback f" + where, params);
        List<RawHit> hits = total == 0
                ? List.of()
                : jdbcClient
                        .sql("SELECT f.id, f.body, f.direction, f.rating, f.created_at FROM feedback f"
                                + where
                                + " ORDER BY f.created_at DESC, f.id DESC LIMIT :limit")
                        .params(params)
                        .query((rs, rowNum) -> {
                            String direction = rs.getString("direction");
                            int rating = rs.getInt("rating");
                            String subtitle = rs.wasNull() ? direction : direction + " · " + rating + "/5";
                            String title = "MANAGER_TO_RECRUIT".equals(direction)
                                    ? "Manager feedback"
                                    : "Recruit feedback";
                            return new RawHit(
                                    rs.getLong("id"),
                                    title,
                                    rs.getString("body"),
                                    toInstant(rs.getTimestamp("created_at")),
                                    subtitle);
                        })
                        .list();
        return new SearchSlice(total, hits);
    }

    public SearchSlice searchNotes(
            AuthenticatedUser caller, String likePattern, LocalDate from, LocalDate to, int limit) {
        Map<String, Object> params = baseParams(likePattern, limit);
        StringBuilder where = new StringBuilder(
                " WHERE (LOWER(n.title) LIKE :pattern ESCAPE '\\' OR LOWER(n.body) LIKE :pattern ESCAPE '\\')");
        if (from != null) {
            where.append(" AND n.entry_date >= :fromDate");
            params.put("fromDate", Date.valueOf(from));
        }
        if (to != null) {
            where.append(" AND n.entry_date <= :toDate");
            params.put("toDate", Date.valueOf(to));
        }
        params.put("callerId", caller.id());
        switch (caller.role()) {
            case RECRUIT -> where.append(" AND n.author_id = :callerId");
            case MANAGER -> where.append(
                    " AND (n.author_id = :callerId OR (n.is_private = FALSE AND EXISTS (SELECT 1 FROM users u WHERE u.id = n.author_id AND u.manager_id = :callerId)))");
            case ADMIN -> where.append(" AND (n.is_private = FALSE OR n.author_id = :callerId)");
        }

        long total = queryCount("SELECT COUNT(*) FROM notes n" + where, params);
        List<RawHit> hits = total == 0
                ? List.of()
                : jdbcClient
                        .sql("SELECT n.id, n.title, n.body, n.entry_date, n.is_private, n.created_at FROM notes n"
                                + where
                                + " ORDER BY n.entry_date DESC, n.id DESC LIMIT :limit")
                        .params(params)
                        .query((rs, rowNum) -> {
                            Date entryDate = rs.getDate("entry_date");
                            boolean isPrivate = rs.getBoolean("is_private");
                            String subtitle = entryDate.toLocalDate() + " · " + (isPrivate ? "Private" : "Shared");
                            return new RawHit(
                                    rs.getLong("id"),
                                    rs.getString("title"),
                                    rs.getString("body"),
                                    toInstant(rs.getTimestamp("created_at")),
                                    subtitle);
                        })
                        .list();
        return new SearchSlice(total, hits);
    }

    /** Detects whether {@code feedback.is_anonymous} exists (added by V41) so anonymous feedback never leaks. */
    boolean hasAnonymousColumn() {
        Long count = jdbcClient
                .sql("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS"
                        + " WHERE UPPER(TABLE_NAME) = 'FEEDBACK' AND UPPER(COLUMN_NAME) = 'IS_ANONYMOUS'")
                .query(Long.class)
                .single();
        return count > 0;
    }

    private long queryCount(String sql, Map<String, Object> params) {
        return jdbcClient.sql(sql).params(params).query(Long.class).single();
    }

    private static Map<String, Object> baseParams(String likePattern, int limit) {
        Map<String, Object> params = new HashMap<>();
        params.put("pattern", likePattern);
        params.put("limit", limit);
        return params;
    }

    private static void appendTimestampFilter(
            StringBuilder where,
            Map<String, Object> params,
            String column,
            LocalDateTime fromTs,
            LocalDateTime toTs) {
        if (fromTs != null) {
            where.append(" AND ").append(column).append(" >= :fromTs");
            params.put("fromTs", fromTs);
        }
        if (toTs != null) {
            where.append(" AND ").append(column).append(" < :toTs");
            params.put("toTs", toTs);
        }
    }

    private static Instant toInstant(Timestamp ts) {
        return ts.toInstant();
    }

    public record RawHit(Long id, String title, String content, Instant timestamp, String subtitle) {}

    public record SearchSlice(long totalCount, List<RawHit> items) {}
}
