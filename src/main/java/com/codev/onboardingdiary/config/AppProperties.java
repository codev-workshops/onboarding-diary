package com.codev.onboardingdiary.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String timezone, Signup signup, Seed seed, boolean demoHints,
                            LoginThrottle loginThrottle) {

    public AppProperties {
        timezone = timezone == null ? "Asia/Kolkata" : timezone;
        signup = signup == null ? new Signup(true) : signup;
        seed = seed == null ? new Seed(false) : seed;
        loginThrottle = loginThrottle == null ? new LoginThrottle(5, 5, 30, 15) : loginThrottle;
    }

    public record Signup(boolean enabled) {
    }

    public record Seed(boolean enabled) {
    }

    public record LoginThrottle(int maxFailuresPerUserIp, int userIpBlockMinutes, int maxFailuresPerIp,
                                int ipWindowMinutes) {
    }
}
