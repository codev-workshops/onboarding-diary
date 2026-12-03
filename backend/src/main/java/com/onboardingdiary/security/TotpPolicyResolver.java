package com.onboardingdiary.security;

import com.onboardingdiary.config.SecurityPolicyProperties;
import com.onboardingdiary.domain.TotpPolicy;
import com.onboardingdiary.domain.UserRole;
import org.springframework.stereotype.Component;

/** Effective TOTP policy per role (Section 15.4). */
@Component
public class TotpPolicyResolver {

    private final SecurityPolicyProperties.Policy policy;

    public TotpPolicyResolver(SecurityPolicyProperties properties) {
        this.policy = properties.getTotp().getPolicy();
    }

    public TotpPolicy effectivePolicy(UserRole role) {
        return switch (role) {
            case ADMIN -> policy.getAdmin();
            case MANAGER -> policy.getManager();
            case RECRUIT -> policy.getRecruit();
            case PENDING -> pendingPolicy();
            case EMAIL_VERIFICATION -> TotpPolicy.NOT_AVAILABLE;
        };
    }

    private TotpPolicy pendingPolicy() {
        TotpPolicy admin = policy.getAdmin();
        if (admin == policy.getManager() && admin == policy.getRecruit() && admin != TotpPolicy.NOT_AVAILABLE) {
            return admin;
        }
        return TotpPolicy.NOT_AVAILABLE;
    }
}
