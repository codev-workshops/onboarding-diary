package com.codev.onboardingdiary.search;

import com.codev.onboardingdiary.search.SearchDtos.SearchResponse;
import com.codev.onboardingdiary.search.SearchDtos.TagCount;
import com.codev.onboardingdiary.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SearchController {

    private final SearchService service;

    public SearchController(SearchService service) {
        this.service = service;
    }

    @GetMapping("/api/search")
    public SearchResponse search(@RequestParam(required = false) String q,
                                 @RequestParam(required = false) List<String> types,
                                 @RequestParam(required = false) List<String> tags,
                                 @RequestParam(required = false) String match,
                                 @RequestParam(required = false) Long recruitId,
                                 @RequestParam(required = false) LocalDate from,
                                 @RequestParam(required = false) LocalDate to,
                                 @RequestParam(required = false) Integer page,
                                 @RequestParam(required = false) Integer size,
                                 @RequestParam(required = false) String status) {
        return service.search(CurrentUser.get(),
                new SearchService.Query(q, types, tags, match, recruitId, from, to, page, size, status));
    }

    @GetMapping("/api/tags")
    public List<TagCount> tags(@RequestParam(required = false) Long recruitId) {
        return service.tags(CurrentUser.get(), recruitId);
    }
}
