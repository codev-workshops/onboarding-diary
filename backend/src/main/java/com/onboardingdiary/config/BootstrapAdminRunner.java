package com.onboardingdiary.config;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.UserRepository;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@RequiredArgsConstructor
public class BootstrapAdminRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final BusinessTime businessTime;

    @Value("${app.bootstrap.admin.email:}")
    private String adminEmail;

    @Value("${app.bootstrap.admin.password:}")
    private String adminPassword;

    @Value("${app.bootstrap.admin.name:System Admin}")
    private String adminName;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        long activeAdmins = userRepository.countByRoleAndAccountStatus(UserRole.ADMIN, AccountStatus.ACTIVE);
        if (activeAdmins > 0) {
            return;
        }
        if (!StringUtils.hasText(adminEmail) || !StringUtils.hasText(adminPassword)) {
            log.warn("No active ADMIN exists and APP_BOOTSTRAP_ADMIN_EMAIL/PASSWORD are not configured.");
            return;
        }
        if (userRepository.existsByEmailIgnoreCase(adminEmail.trim())) {
            return;
        }

        Department generalDept = departmentRepository.findByCode("GENERAL").orElse(null);

        User admin = new User();
        admin.setEmail(adminEmail.trim().toLowerCase(Locale.ROOT));
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.setName(adminName.trim());
        admin.setRole(UserRole.ADMIN);
        admin.setAccountStatus(AccountStatus.ACTIVE);
        admin.setDepartment(generalDept);
        admin.setTokensValidAfter(businessTime.now());

        userRepository.save(admin);
        log.info("Bootstrapped initial ADMIN user: {}", admin.getEmail());
    }
}
