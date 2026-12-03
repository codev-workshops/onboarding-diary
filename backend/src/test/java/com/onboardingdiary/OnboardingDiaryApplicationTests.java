package com.onboardingdiary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OnboardingDiaryApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Test
    void contextLoadsAndBootstrapsInitialAdmin() {
        assertThat(userRepository.countByRoleAndAccountStatus(UserRole.ADMIN, AccountStatus.ACTIVE))
                .isEqualTo(1L);
        assertThat(userRepository.findByEmailIgnoreCase("admin@onboardingdiary.local"))
                .isPresent();
    }

    @Test
    void actuatorHealthAndOpenApiAreAccessible() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Onboarding Diary API"));
    }
}
