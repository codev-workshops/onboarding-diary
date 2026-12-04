package com.onboardingdiary.controller;

import com.onboardingdiary.dto.RecruitOptionResponse;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.RecruitLookupService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recruits")
@RequiredArgsConstructor
public class RecruitLookupController {

    private final RecruitLookupService recruitLookupService;

    @GetMapping
    public List<RecruitOptionResponse> listRecruits(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "assignable", defaultValue = "false") boolean assignable,
            @RequestParam(name = "current_only", defaultValue = "false") boolean currentOnly
    ) {
        return recruitLookupService.searchRecruits(currentUser, query, departmentId, assignable, currentOnly);
    }
}
