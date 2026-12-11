package com.codev.diary.search;

import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.security.AuthenticatedUser;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SearchService {

    static final int MIN_QUERY_LENGTH = 2;
    static final int MAX_QUERY_LENGTH = 100;
    static final int DEFAULT_LIMIT_PER_TYPE = 5;
    static final int MIN_LIMIT_PER_TYPE = 1;
    static final int MAX_LIMIT_PER_TYPE = 20;

    private static final List<SearchEntityType> ALL_TYPES = List.of(
            SearchEntityType.TASK, SearchEntityType.ISSUE, SearchEntityType.FEEDBACK, SearchEntityType.NOTE);

    private final SearchQueryRepository repository;

    public SearchService(SearchQueryRepository repository) {
        this.repository = repository;
    }

    public SearchResponse search(
            AuthenticatedUser caller,
            String rawQuery,
            List<SearchEntityType> requestedTypes,
            LocalDate from,
            LocalDate to,
            Integer limitPerType) {
        String query = validateQuery(rawQuery);
        validateDateRange(from, to);
        int limit = validateLimit(limitPerType);
        List<SearchEntityType> types = resolveTypes(requestedTypes);

        String likePattern = SearchHighlighter.toLikePattern(query);
        LocalDateTime fromTs = from != null ? from.atStartOfDay() : null;
        LocalDateTime toTs = to != null ? to.plusDays(1).atStartOfDay() : null;

        List<SearchGroupDto> groups = new ArrayList<>(types.size());
        long totalMatches = 0;

        for (SearchEntityType type : types) {
            SearchQueryRepository.SearchSlice slice = switch (type) {
                case TASK -> repository.searchTasks(caller, likePattern, fromTs, toTs, limit);
                case ISSUE -> repository.searchIssues(caller, likePattern, fromTs, toTs, limit);
                case FEEDBACK -> repository.searchFeedback(caller, likePattern, fromTs, toTs, limit);
                case NOTE -> repository.searchNotes(caller, likePattern, from, to, limit);
            };
            List<SearchHitDto> hits = slice.items().stream()
                    .map(raw -> toHitDto(type, raw, query))
                    .toList();
            groups.add(new SearchGroupDto(type, slice.totalCount(), hits));
            totalMatches += slice.totalCount();
        }

        return new SearchResponse(query, from, to, totalMatches, List.copyOf(groups));
    }

    private static SearchHitDto toHitDto(SearchEntityType type, SearchQueryRepository.RawHit raw, String query) {
        String title = raw.title();
        String snippet = SearchHighlighter.extractSnippet(raw.content(), query);
        return new SearchHitDto(
                raw.id(),
                type,
                title,
                snippet,
                SearchHighlighter.findHighlights(title, query),
                SearchHighlighter.findHighlights(snippet, query),
                raw.timestamp(),
                targetUrlFor(type, raw.id()),
                raw.subtitle());
    }

    static String targetUrlFor(SearchEntityType type, Long id) {
        return switch (type) {
            case TASK -> "/tasks?highlight=" + id;
            case ISSUE -> "/issues/" + id;
            case FEEDBACK -> "/feedback?highlight=" + id;
            case NOTE -> "/notes?highlight=" + id;
        };
    }

    private static String validateQuery(String rawQuery) {
        if (rawQuery == null) {
            throw InvalidRequestException.forField("q", "q is required and must be 2 to 100 characters.");
        }
        String trimmed = rawQuery.trim();
        if (trimmed.length() < MIN_QUERY_LENGTH || trimmed.length() > MAX_QUERY_LENGTH) {
            throw InvalidRequestException.forField("q", "q must be between 2 and 100 characters.");
        }
        return trimmed;
    }

    private static void validateDateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw InvalidRequestException.forField("from", "from date must not be after to date.");
        }
    }

    private static int validateLimit(Integer limitPerType) {
        if (limitPerType == null) {
            return DEFAULT_LIMIT_PER_TYPE;
        }
        if (limitPerType < MIN_LIMIT_PER_TYPE || limitPerType > MAX_LIMIT_PER_TYPE) {
            throw InvalidRequestException.forField(
                    "limitPerType", "limitPerType must be between 1 and 20.");
        }
        return limitPerType;
    }

    private static List<SearchEntityType> resolveTypes(List<SearchEntityType> requestedTypes) {
        if (requestedTypes == null || requestedTypes.isEmpty()) {
            return ALL_TYPES;
        }
        return List.copyOf(new LinkedHashSet<>(requestedTypes));
    }
}
