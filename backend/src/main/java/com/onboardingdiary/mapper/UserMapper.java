package com.onboardingdiary.mapper;

import com.onboardingdiary.domain.EmailVerification;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.domain.UserTotp;
import com.onboardingdiary.dto.TwoFactorStatusResponse;
import com.onboardingdiary.dto.UserProfileResponse;
import com.onboardingdiary.repository.EmailVerificationRepository;
import com.onboardingdiary.repository.UserRecoveryCodeRepository;
import com.onboardingdiary.repository.UserTotpRepository;
import com.onboardingdiary.security.TotpPolicyResolver;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UserMapper {

    private final TotpPolicyResolver policyResolver;
    private final UserTotpRepository totpRepository;
    private final UserRecoveryCodeRepository recoveryCodeRepository;
    private final EmailVerificationRepository emailVerificationRepository;

    public UserProfileResponse toProfileResponse(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRole(),
                user.getAccountStatus(),
                user.getDepartment() != null ? user.getDepartment().getId() : null,
                user.getDepartment() != null ? user.getDepartment().getName() : null,
                user.getManager() != null ? user.getManager().getId() : null,
                user.getManager() != null ? user.getManager().getName() : null,
                user.getStartDate(),
                user.getVersion(),
                twoFactorStatus(user),
                emailVerificationExpiresAt(user)
        );
    }

    public Instant emailVerificationExpiresAt(User user) {
        if (user.getRole() != UserRole.EMAIL_VERIFICATION) {
            return null;
        }
        return emailVerificationRepository.findByUserId(user.getId()).map(EmailVerification::getExpiresAt).orElse(null);
    }

    public TwoFactorStatusResponse twoFactorStatus(User user) {
        Optional<UserTotp> totp = totpRepository.findByUserId(user.getId()).filter(UserTotp::isEnrolled);
        return new TwoFactorStatusResponse(
                policyResolver.effectivePolicy(user.getRole()),
                totp.isPresent(),
                totp.map(UserTotp::getEnrolledAt).orElse(null),
                totp.isPresent() ? recoveryCodeRepository.countByUserIdAndUsedAtIsNull(user.getId()) : 0
        );
    }
}
