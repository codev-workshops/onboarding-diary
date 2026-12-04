package com.onboardingdiary.controller;

import com.onboardingdiary.domain.TagMatchMode;
import com.onboardingdiary.dto.SearchResponse;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.SearchService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class SearchController {

    private final SearchService searchService;

    @GetMapping
    public SearchResponse search(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size
    ) {
        return searchService.search(currentUser, q, type, tags, tagMatch, recruitId, departmentId, page, size);
    }
}
