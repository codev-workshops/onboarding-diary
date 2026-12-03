package com.onboardingdiary.service;

import com.onboardingdiary.repository.MfaChallengeRepository;
import com.onboardingdiary.repository.UserTotpRepository;
import java.time.Instant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Purge steps for expired login challenges and unfinished TOTP setups (Section 15.5). */
@Configuration
public class TwoFactorPurgeSteps {

    @Bean
    PurgeStep mfaChallengePurgeStep(MfaChallengeRepository repository) {
        return new PurgeStep() {
            @Override
            public String name() {
                return "mfaChallenges";
            }

            @Override
            public int purge(Instant now) {
                return repository.deleteExpiredOrConsumed(now);
            }
        };
    }

    @Bean
    PurgeStep totpSetupPurgeStep(UserTotpRepository repository) {
        return new PurgeStep() {
            @Override
            public String name() {
                return "totpSetups";
            }

            @Override
            public int purge(Instant now) {
                return repository.deleteExpiredUnfinishedSetups(now) + repository.clearExpiredPendingDeviceChanges(now);
            }
        };
    }
}
