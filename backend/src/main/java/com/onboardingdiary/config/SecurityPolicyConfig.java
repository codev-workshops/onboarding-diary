package com.onboardingdiary.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(SecurityPolicyProperties.class)
public class SecurityPolicyConfig {
}
