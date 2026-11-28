package com.codev.onboardingdiary.analytics;

import com.codev.onboardingdiary.analytics.AnalyticsDtos.Analytics;
import com.codev.onboardingdiary.security.CurrentUser;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AnalyticsController {

    private final AnalyticsService service;

    public AnalyticsController(AnalyticsService service) {
        this.service = service;
    }

    @GetMapping("/api/analytics/recruits/{recruitId}")
    public Analytics recruit(@PathVariable Long recruitId,
                             @RequestParam(required = false) LocalDate from,
                             @RequestParam(required = false) LocalDate to,
                             @RequestParam(required = false) String granularity) {
        return service.forRecruit(CurrentUser.get(), recruitId, from, to, granularity);
    }

    @GetMapping("/api/analytics/team")
    public Analytics team(@RequestParam(required = false) LocalDate from,
                          @RequestParam(required = false) LocalDate to,
                          @RequestParam(required = false) String granularity) {
        return service.forTeam(CurrentUser.get(), from, to, granularity);
    }
}
