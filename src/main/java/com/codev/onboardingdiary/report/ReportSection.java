package com.codev.onboardingdiary.report;

import com.codev.onboardingdiary.common.ApiException;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

public enum ReportSection {
    TASKS,
    ISSUES,
    FEEDBACK,
    NOTES;

    public static Set<ReportSection> parse(String value) {
        if (value == null || value.isBlank()) {
            return EnumSet.allOf(ReportSection.class);
        }
        Set<ReportSection> sections = EnumSet.noneOf(ReportSection.class);
        for (String part : value.split(",")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                sections.add(valueOf(part.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw ApiException.invalidField("sections", "must be a comma-separated subset of tasks,issues,feedback,notes");
            }
        }
        if (sections.isEmpty()) {
            throw ApiException.invalidField("sections", "must include at least one section");
        }
        return sections;
    }
}
