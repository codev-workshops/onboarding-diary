package com.codev.onboardingdiary.entry;

import java.time.Instant;
import java.time.LocalDate;

/** One line of a "recent activity" feed. */
public record ActivityItem(String type, Long id, Long recruitId, String recruitName, String title, LocalDate date,
                           String badge, Instant createdAt) {
}
