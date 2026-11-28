package com.codev.onboardingdiary.observability;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Adds a non-sensitive {@code app} section to /actuator/info: name, version, active profiles and run mode. */
@Component
public class AppInfoContributor implements InfoContributor {

    private final Environment env;
    private final ObjectProvider<BuildProperties> build;

    public AppInfoContributor(Environment env, ObjectProvider<BuildProperties> build) {
        this.env = env;
        this.build = build;
    }

    @Override
    public void contribute(Info.Builder builder) {
        BuildProperties props = build.getIfAvailable();
        List<String> profiles = Arrays.asList(env.getActiveProfiles());
        Map<String, Object> app = new LinkedHashMap<>();
        app.put("name", env.getProperty("spring.application.name"));
        app.put("displayName", props != null ? props.getName() : null);
        app.put("version", props != null ? props.getVersion() : "unknown");
        app.put("profiles", profiles);
        app.put("mode", mode(profiles));
        builder.withDetail("app", app);
    }

    static String mode(List<String> profiles) {
        if (profiles.contains("prod")) {
            return "production";
        }
        if (profiles.contains("dev")) {
            return "development";
        }
        if (profiles.contains("test")) {
            return "test";
        }
        return "default";
    }
}
