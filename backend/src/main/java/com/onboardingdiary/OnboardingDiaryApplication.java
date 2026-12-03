package com.onboardingdiary;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@SpringBootApplication
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
@EnableCaching
public class OnboardingDiaryApplication {

    public static void main(String[] args) {
        SpringApplication.run(OnboardingDiaryApplication.class, args);
    }
}
