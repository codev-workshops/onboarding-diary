package com.codev.onboardingdiary.search;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.observability.AppMetrics;
import com.codev.onboardingdiary.common.DateRange;
import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.search.RecruitScope.Scope;
import com.codev.onboardingdiary.search.SearchDtos.EntryType;
import com.codev.onboardingdiary.search.SearchDtos.SearchResponse;
import com.codev.onboardingdiary.search.SearchDtos.SearchResult;
import com.codev.onboardingdiary.search.SearchDtos.TagCount;
import com.codev.onboardingdiary.security.AppUserDetails;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cross-category search (REQUIREMENTS.md §7 E1) over tasks, issues, feedback and notes within the caller's scope. */
@Service
@Transactional(readOnly = true)
public class SearchService {

    static final int SNIPPET_LENGTH = 160;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final int TAG_CLOUD_LIMIT = 50;

    /** Per-type SELECT with a common column list; {@code %s} receives the scope/date/text/tag conditions. */
    private static final Map<EntryType, String> SELECTS = Map.of(
            EntryType.TASK, "SELECT 'TASK' AS type, t.id, t.recruit_id, t.title, t.description AS body, "
                    + "t.task_date AS entry_date, t.status, t.tags FROM tasks t WHERE 1=1%s",
            EntryType.ISSUE, "SELECT 'ISSUE' AS type, t.id, t.recruit_id, t.title, "
                    + "CONCAT_WS(' — ', t.description, t.resolution) AS body, t.issue_date AS entry_date, "
                    + "t.status, t.tags FROM issues t WHERE 1=1%s",
            EntryType.FEEDBACK, "SELECT 'FEEDBACK' AS type, t.id, t.recruit_id, "
                    + "CONCAT_WS(' — ', t.source, t.given_by) AS title, t.content AS body, "
                    + "t.feedback_date AS entry_date, t.sentiment AS status, t.tags FROM feedback_notes t WHERE 1=1%s",
            EntryType.NOTE, "SELECT 'NOTE' AS type, t.id, t.recruit_id, t.title, t.content AS body, "
                    + "t.note_date AS entry_date, CASE WHEN t.pinned THEN 'PINNED' END AS status, t.tags "
                    + "FROM general_notes t WHERE 1=1%s");

    private static final Map<EntryType, String> TEXT_COLUMNS = Map.of(
            EntryType.TASK, "LOWER(t.title) LIKE :q ESCAPE '\\' OR LOWER(COALESCE(t.description, '')) LIKE :q ESCAPE '\\'",
            EntryType.ISSUE, "LOWER(t.title) LIKE :q ESCAPE '\\' OR LOWER(COALESCE(t.description, '')) LIKE :q ESCAPE '\\'"
                    + " OR LOWER(COALESCE(t.resolution, '')) LIKE :q ESCAPE '\\'",
            EntryType.FEEDBACK, "LOWER(t.content) LIKE :q ESCAPE '\\' OR LOWER(COALESCE(t.given_by, '')) LIKE :q ESCAPE '\\'",
            EntryType.NOTE, "LOWER(t.title) LIKE :q ESCAPE '\\' OR LOWER(t.content) LIKE :q ESCAPE '\\'");

    private static final Map<EntryType, String> DATE_COLUMNS = Map.of(
            EntryType.TASK, "t.task_date", EntryType.ISSUE, "t.issue_date",
            EntryType.FEEDBACK, "t.feedback_date", EntryType.NOTE, "t.note_date");

    private final NamedParameterJdbcTemplate jdbc;
    private final RecruitScope scopes;
    private final AppMetrics metrics;

    public SearchService(NamedParameterJdbcTemplate jdbc, RecruitScope scopes, AppMetrics metrics) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.metrics = metrics;
    }

    public record Query(String q, List<String> types, List<String> tags, String match, Long recruitId,
                        LocalDate from, LocalDate to, Integer page, Integer size, String status) {
    }

    public SearchResponse search(AppUserDetails caller, Query query) {
        return metrics.timeSearch(() -> doSearch(caller, query));
    }

    private SearchResponse doSearch(AppUserDetails caller, Query query) {
        DateRange.checkQuery(query.q());
        DateRange range = DateRange.ofOptional(query.from(), query.to());
        String q = query.q() == null || query.q().isBlank() ? null : query.q().trim();
        Set<EntryType> types = parseTypes(query.types());
        List<String> tags = parseTags(query.tags());
        boolean matchAll = parseMatch(query.match());
        String status = parseStatus(query.status());
        int size = query.size() == null ? DEFAULT_SIZE : query.size();
        int page = query.page() == null ? 0 : query.page();
        if (page < 0) {
            throw ApiException.invalidField("page", "must be 0 or greater");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw ApiException.invalidField("size", "must be between 1 and " + MAX_SIZE);
        }
        Scope scope = scopes.resolve(caller, query.recruitId());
        Map<EntryType, Long> counts = new EnumMap<>(EntryType.class);
        if (scope.isEmpty()) {
            return new SearchResponse(List.of(), 0, counts, page, size, 0);
        }

        MapSqlParameterSource params = new MapSqlParameterSource();
        if (!scope.isAll()) {
            params.addValue("recruitIds", scope.recruitIds());
        }
        if (q != null) {
            params.addValue("q", "%" + escapeLike(q.toLowerCase(Locale.ROOT)) + "%");
        }
        params.addValue("from", range.from()).addValue("to", range.to()).addValue("status", status);
        String statusFilter = status == null ? "" : " WHERE status = :status";
        for (int i = 0; i < tags.size(); i++) {
            params.addValue("tag" + i, "%," + tags.get(i) + ",%");
        }
        String union = String.join(" UNION ALL ", types.stream()
                .map(type -> SELECTS.get(type).formatted(conditions(type, scope, q != null, range, tags.size(), matchAll)))
                .toList());

        jdbc.query("SELECT type, COUNT(*) AS n FROM (" + union + ") r" + statusFilter + " GROUP BY type", params,
                rs -> {
                    counts.put(EntryType.valueOf(rs.getString("type")), rs.getLong("n"));
                });
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        Map<Long, String> names = total == 0 ? Map.of() : scopes.names(scope);
        params.addValue("limit", size).addValue("offset", (long) page * size);
        List<SearchResult> results = total == 0 ? List.of() : jdbc.query(
                "SELECT * FROM (" + union + ") r" + statusFilter + " ORDER BY entry_date DESC, type, id DESC LIMIT :limit OFFSET :offset",
                params, (rs, n) -> {
                    EntryType type = EntryType.valueOf(rs.getString("type"));
                    Long recruitId = rs.getLong("recruit_id");
                    String body = rs.getString("body");
                    String title = rs.getString("title");
                    if (type == EntryType.FEEDBACK) {
                        title = feedbackTitle(title);
                    }
                    return new SearchResult(type, rs.getLong("id"), recruitId, names.get(recruitId), title,
                            snippet(body, q), rs.getObject("entry_date", LocalDate.class), rs.getString("status"),
                            TagUtils.toList(rs.getString("tags")));
                });
        return new SearchResponse(results, total, counts, page, size, (int) ((total + size - 1) / size));
    }

    public List<TagCount> tags(AppUserDetails caller, Long recruitId) {
        Scope scope = scopes.resolve(caller, recruitId);
        if (scope.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (!scope.isAll()) {
            params.addValue("recruitIds", scope.recruitIds());
        }
        String where = RecruitScope.clause("recruit_id").apply(scope) + " AND tags IS NOT NULL";
        String sql = String.join(" UNION ALL ",
                "SELECT tags FROM tasks WHERE 1=1" + where,
                "SELECT tags FROM issues WHERE 1=1" + where,
                "SELECT tags FROM feedback_notes WHERE 1=1" + where,
                "SELECT tags FROM general_notes WHERE 1=1" + where);
        Map<String, Long> counts = new HashMap<>();
        jdbc.query(sql, params, rs -> {
            TagUtils.toList(rs.getString("tags")).forEach(tag -> counts.merge(tag, 1L, Long::sum));
        });
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(TAG_CLOUD_LIMIT)
                .map(e -> new TagCount(e.getKey(), e.getValue()))
                .toList();
    }

    private static String conditions(EntryType type, Scope scope, boolean hasText, DateRange range, int tagCount,
                                     boolean matchAll) {
        StringBuilder sb = new StringBuilder(RecruitScope.clause("t.recruit_id").apply(scope));
        if (range.from() != null) {
            sb.append(" AND ").append(DATE_COLUMNS.get(type)).append(" >= :from");
        }
        if (range.to() != null) {
            sb.append(" AND ").append(DATE_COLUMNS.get(type)).append(" <= :to");
        }
        if (hasText) {
            sb.append(" AND (").append(TEXT_COLUMNS.get(type)).append(')');
        }
        if (tagCount > 0) {
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < tagCount; i++) {
                parts.add("CONCAT(',', COALESCE(t.tags, ''), ',') LIKE :tag" + i);
            }
            sb.append(" AND (").append(String.join(matchAll ? " AND " : " OR ", parts)).append(')');
        }
        return sb.toString();
    }

    static String parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String status = raw.trim().toUpperCase(Locale.ROOT);
        if (!status.matches("[A-Z_]{1,20}")) {
            throw ApiException.invalidField("status", "must be a status or sentiment value such as COMPLETED");
        }
        return status;
    }

    static Set<EntryType> parseTypes(List<String> raw) {
        Set<EntryType> types = EnumSet.noneOf(EntryType.class);
        for (String value : split(raw)) {
            try {
                types.add(EntryType.valueOf(value.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw ApiException.invalidField("types", "must be TASK, ISSUE, FEEDBACK or NOTE (invalid: '" + value + "')");
            }
        }
        return types.isEmpty() ? EnumSet.allOf(EntryType.class) : types;
    }

    static List<String> parseTags(List<String> raw) {
        String normalized = TagUtils.normalize(split(raw));
        return TagUtils.toList(normalized);
    }

    static boolean parseMatch(String match) {
        if (match == null || match.isBlank() || "all".equalsIgnoreCase(match)) {
            return true;
        }
        if ("any".equalsIgnoreCase(match)) {
            return false;
        }
        throw ApiException.invalidField("match", "must be 'all' or 'any'");
    }

    private static List<String> split(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        Set<String> values = new LinkedHashSet<>();
        raw.forEach(v -> {
            for (String part : v.split(",")) {
                if (!part.isBlank()) {
                    values.add(part.trim());
                }
            }
        });
        return List.copyOf(values);
    }

    /** A window of the body around the first match, or its start when there is no text query. */
    static String snippet(String body, String q) {
        if (body == null || body.isBlank()) {
            return null;
        }
        String text = body.replaceAll("\\s+", " ").trim();
        if (text.length() <= SNIPPET_LENGTH) {
            return text;
        }
        int at = q == null ? -1 : text.toLowerCase(Locale.ROOT).indexOf(q.toLowerCase(Locale.ROOT));
        int start = at < 0 ? 0 : Math.max(0, at - SNIPPET_LENGTH / 3);
        int end = Math.min(text.length(), start + SNIPPET_LENGTH);
        start = Math.max(0, end - SNIPPET_LENGTH);
        return (start > 0 ? "…" : "") + text.substring(start, end).trim() + (end < text.length() ? "…" : "");
    }

    private static String feedbackTitle(String sourceAndGiver) {
        if (sourceAndGiver == null) {
            return "Feedback";
        }
        String[] parts = sourceAndGiver.split(" — ", 2);
        String source = parts[0].replace('_', ' ').toLowerCase(Locale.ROOT);
        String label = "Feedback · " + Character.toUpperCase(source.charAt(0)) + source.substring(1);
        return parts.length > 1 ? label + " — " + parts[1] : label;
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
