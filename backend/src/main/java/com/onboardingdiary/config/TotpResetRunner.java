package com.onboardingdiary.config;

import com.onboardingdiary.domain.User;
import com.onboardingdiary.repository.UserRecoveryCodeRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.repository.UserTotpRepository;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Operations emergency reset (US-39): {@code APP_SECURITY_TOTP_RESET_EMAIL} clears one user's TOTP at startup. */
@Slf4j
@Component
@Order(20)
@RequiredArgsConstructor
public class TotpResetRunner implements ApplicationRunner {

    private final SecurityPolicyProperties properties;
    private final UserRepository userRepository;
    private final UserTotpRepository totpRepository;
    private final UserRecoveryCodeRepository recoveryCodeRepository;
    private final BusinessTime businessTime;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        String email = properties.getTotp().getResetEmail();
        if (email == null || email.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalized).orElse(null);
        if (user == null) {
            log.warn("APP_SECURITY_TOTP_RESET_EMAIL is set but no user has email {}; nothing was reset.", normalized);
            return;
        }
        boolean hadEnrollment = totpRepository.findByUserId(user.getId()).isPresent()
                || recoveryCodeRepository.countByUserIdAndUsedAtIsNull(user.getId()) > 0;
        if (!hadEnrollment) {
            log.warn("APP_SECURITY_TOTP_RESET_EMAIL: {} has no two-factor enrollment; nothing was reset. "
                    + "Remove the variable.", normalized);
            return;
        }
        totpRepository.deleteByUserIdBulk(user.getId());
        recoveryCodeRepository.deleteByUserIdBulk(user.getId());
        user.setTokensValidAfter(businessTime.now().plusMillis(1));
        userRepository.saveAndFlush(user);
        log.warn("EMERGENCY TOTP RESET: removed two-factor enrollment and recovery codes for {} and revoked "
                + "their sessions (APP_SECURITY_TOTP_RESET_EMAIL). Remove the variable now.", normalized);
    }
}
