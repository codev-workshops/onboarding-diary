package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.repository.PasswordResetTokenRepository;
import com.onboardingdiary.repository.UserRepository;
import java.time.Instant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cleanup steps for {@link ExpiredDataPurgeJob} (Section 21.2). */
@Configuration
public class AccountRecoveryPurgeSteps {

    @Bean
    PurgeStep unverifiedAccountPurgeStep(UserRepository repository) {
        return new PurgeStep() {
            @Override
            public String name() {
                return "unverifiedAccounts";
            }

            @Override
            public int purge(Instant now) {
                return repository.deleteExpiredUnverified(now);
            }
        };
    }

    @Bean
    PurgeStep passwordResetTokenPurgeStep(PasswordResetTokenRepository repository, BusinessTime businessTime) {
        return new PurgeStep() {
            @Override
            public String name() {
                return "passwordResetTokens";
            }

            @Override
            public int purge(Instant now) {
                return repository.deleteSpent(now, businessTime.today());
            }
        };
    }
}
