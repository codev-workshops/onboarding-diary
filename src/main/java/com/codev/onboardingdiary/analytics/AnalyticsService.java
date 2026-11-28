package com.codev.onboardingdiary.analytics;

import com.codev.onboardingdiary.analytics.AnalyticsDtos.Analytics;
import com.codev.onboardingdiary.analytics.AnalyticsDtos.Granularity;
import com.codev.onboardingdiary.analytics.AnalyticsDtos.Period;
import com.codev.onboardingdiary.analytics.AnalyticsDtos.Point;
import com.codev.onboardingdiary.analytics.AnalyticsDtos.Series;
import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.common.DateRange;
import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.search.RecruitScope;
import com.codev.onboardingdiary.search.RecruitScope.Scope;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.user.Role;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Aggregated chart series for dashboards (REQUIREMENTS.md §7 E2). */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    static final int DEFAULT_WEEKS = 8;
    static final int MAX_DAYS = 366;
    static final int MAX_DAY_BUCKETS = 92;
    static final int TOP_TAGS = 8;
    static final String UNTAGGED = "(untagged)";
    static final String OTHER_TAGS = "(other tags)";

    private final NamedParameterJdbcTemplate jdbc;
    private final RecruitScope scopes;
    private final Clock clock;

    public AnalyticsService(NamedParameterJdbcTemplate jdbc, RecruitScope scopes, Clock clock) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.clock = clock;
    }

    public Analytics forRecruit(AppUserDetails caller, Long recruitId, LocalDate from, LocalDate to, String granularity) {
        return build(scopes.resolve(caller, recruitId), from, to, granularity);
    }

    public Analytics forTeam(AppUserDetails caller, LocalDate from, LocalDate to, String granularity) {
        if (caller.is(Role.NEW_RECRUIT)) {
            throw ApiException.forbidden("Team analytics are available to managers and admins");
        }
        return build(scopes.resolve(caller, null), from, to, granularity);
    }

    private Analytics build(Scope scope, LocalDate fromParam, LocalDate toParam, String granularityParam) {
        LocalDate to = toParam == null ? LocalDate.now(clock) : toParam;
        LocalDate from = fromParam == null ? weekStart(to).minusWeeks(DEFAULT_WEEKS - 1L) : fromParam;
        DateRange.ofOptional(from, to);
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw ApiException.invalidField("to", "date range must be at most " + MAX_DAYS + " days");
        }
        Granularity granularity = parseGranularity(granularityParam);
        if (granularity == Granularity.DAY && ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAY_BUCKETS) {
            throw ApiException.invalidField("granularity", "daily charts are limited to " + MAX_DAY_BUCKETS + " days; use week");
        }
        List<Period> periods = periods(from, to, granularity);
        Map<String, Integer> index = new HashMap<>();
        periods.forEach(p -> index.put(p.x(), index.size()));

        double[] tasksCompleted = new double[periods.size()];
        double[] tasksLogged = new double[periods.size()];
        double[] issuesOpened = new double[periods.size()];
        double[] issuesResolved = new double[periods.size()];
        double[] resolveDaysTotal = new double[periods.size()];
        double[] feedbackLogged = new double[periods.size()];
        double[] notesLogged = new double[periods.size()];
        Map<String, Long> minutesByTag = new HashMap<>();

        if (!scope.isEmpty()) {
            MapSqlParameterSource params = new MapSqlParameterSource("from", from).addValue("to", to);
            if (!scope.isAll()) {
                params.addValue("recruitIds", scope.recruitIds());
            }
            String inScope = scope.isAll() ? "" : " AND recruit_id IN (:recruitIds)";
            jdbc.query("SELECT task_date, status, time_spent_minutes, tags FROM tasks "
                    + "WHERE task_date BETWEEN :from AND :to" + inScope, params, rs -> {
                        int i = index.get(key(rs.getObject("task_date", LocalDate.class), granularity));
                        tasksLogged[i]++;
                        if ("COMPLETED".equals(rs.getString("status"))) {
                            tasksCompleted[i]++;
                        }
                        int minutes = rs.getInt("time_spent_minutes");
                        if (minutes > 0) {
                            List<String> tags = TagUtils.toList(rs.getString("tags"));
                            (tags.isEmpty() ? List.of(UNTAGGED) : tags).forEach(t -> minutesByTag.merge(t, (long) minutes, Long::sum));
                        }
                    });
            jdbc.query("SELECT issue_date FROM issues WHERE issue_date BETWEEN :from AND :to" + inScope, params,
                    rs -> {
                        issuesOpened[index.get(key(rs.getObject("issue_date", LocalDate.class), granularity))]++;
                    });
            jdbc.query("SELECT issue_date, resolved_at FROM issues WHERE status = 'RESOLVED' AND resolved_at IS NOT NULL"
                    + inScope, params, rs -> {
                        LocalDate resolved = rs.getObject("resolved_at", OffsetDateTime.class)
                                .atZoneSameInstant(clock.getZone()).toLocalDate();
                        if (resolved.isBefore(from) || resolved.isAfter(to)) {
                            return;
                        }
                        int i = index.get(key(resolved, granularity));
                        issuesResolved[i]++;
                        LocalDate opened = rs.getObject("issue_date", LocalDate.class);
                        resolveDaysTotal[i] += Math.max(0, ChronoUnit.DAYS.between(opened, resolved));
                    });
            jdbc.query("SELECT feedback_date FROM feedback_notes WHERE feedback_date BETWEEN :from AND :to" + inScope,
                    params, rs -> {
                        feedbackLogged[index.get(key(rs.getObject("feedback_date", LocalDate.class), granularity))]++;
                    });
            jdbc.query("SELECT note_date FROM general_notes WHERE note_date BETWEEN :from AND :to" + inScope, params,
                    rs -> {
                        notesLogged[index.get(key(rs.getObject("note_date", LocalDate.class), granularity))]++;
                    });
        }

        double[] avgResolveDays = new double[periods.size()];
        for (int i = 0; i < periods.size(); i++) {
            avgResolveDays[i] = issuesResolved[i] == 0 ? 0 : Math.round(resolveDaysTotal[i] / issuesResolved[i] * 10) / 10.0;
        }
        List<Series> series = List.of(
                series("tasksCompleted", "Tasks completed", periods, tasksCompleted),
                series("tasksLogged", "Tasks logged", periods, tasksLogged),
                series("issuesOpened", "Issues opened", periods, issuesOpened),
                series("issuesResolved", "Issues resolved", periods, issuesResolved),
                series("avgDaysToResolve", "Average days to resolve", periods, avgResolveDays),
                series("feedbackLogged", "Feedback notes", periods, feedbackLogged),
                series("notesLogged", "Notes", periods, notesLogged));
        return new Analytics(from, to, granularity, scopes.recruitCount(scope), periods, series, topTags(minutesByTag));
    }

    static Granularity parseGranularity(String raw) {
        if (raw == null || raw.isBlank()) {
            return Granularity.WEEK;
        }
        try {
            return Granularity.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw ApiException.invalidField("granularity", "must be 'day' or 'week'");
        }
    }

    static List<Period> periods(LocalDate from, LocalDate to, Granularity granularity) {
        List<Period> periods = new ArrayList<>();
        if (granularity == Granularity.DAY) {
            for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                periods.add(new Period(d.toString(), d, d));
            }
            return periods;
        }
        for (LocalDate start = weekStart(from); !start.isAfter(to); start = start.plusWeeks(1)) {
            LocalDate end = start.plusDays(6);
            periods.add(new Period(key(start, granularity), start.isBefore(from) ? from : start, end.isAfter(to) ? to : end));
        }
        return periods;
    }

    static String key(LocalDate date, Granularity granularity) {
        if (granularity == Granularity.DAY) {
            return date.toString();
        }
        return String.format(Locale.ROOT, "%d-W%02d", date.get(IsoFields.WEEK_BASED_YEAR),
                date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static List<Point> topTags(Map<String, Long> minutesByTag) {
        List<Map.Entry<String, Long>> sorted = minutesByTag.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .toList();
        Map<String, Long> top = new LinkedHashMap<>();
        long other = 0;
        for (int i = 0; i < sorted.size(); i++) {
            if (i < TOP_TAGS) {
                top.put(sorted.get(i).getKey(), sorted.get(i).getValue());
            } else {
                other += sorted.get(i).getValue();
            }
        }
        if (other > 0) {
            top.put(OTHER_TAGS, other);
        }
        return top.entrySet().stream().map(e -> new Point(e.getKey(), e.getValue())).toList();
    }

    private static Series series(String key, String name, List<Period> periods, double[] values) {
        List<Point> points = new ArrayList<>(periods.size());
        for (int i = 0; i < periods.size(); i++) {
            points.add(new Point(periods.get(i).x(), values[i]));
        }
        return new Series(key, name, points);
    }
}
