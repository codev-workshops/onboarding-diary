package com.onboardingdiary.controller;

import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.TagService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tags")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class TagController {

    private final TagService tagService;

    @GetMapping("/suggest")
    public List<String> suggest(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "prefix", required = false) String prefix
    ) {
        return tagService.suggest(currentUser, prefix);
    }
}
