package com.codev.onboardingdiary.observability;

import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Component;

/**
 * Security/audit events on the {@code audit} logger as {@code event=... key=value} lines; the same pairs are attached
 * as SLF4J key-values so structured (ECS/Logstash) output gets them as fields. Callers must never pass secrets
 * (passwords, tokens, session ids); values are stripped of control characters to prevent log forging.
 */
@Component
public class AuditLog {

    static final String LOGGER = "audit";
    private static final Logger log = LoggerFactory.getLogger(LOGGER);
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int MAX_VALUE = 100;

    public void info(String event, Object... keyValues) {
        write(Level.INFO, event, keyValues);
    }

    public void warn(String event, Object... keyValues) {
        write(Level.WARN, event, keyValues);
    }

    private void write(Level level, String event, Object[] keyValues) {
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("keyValues must be key/value pairs");
        }
        StringBuilder message = new StringBuilder("event=").append(event);
        LoggingEventBuilder builder = log.atLevel(level).addKeyValue("event", event);
        for (int i = 0; i < keyValues.length; i += 2) {
            String key = String.valueOf(keyValues[i]);
            String value = clean(keyValues[i + 1]);
            message.append(' ').append(key).append('=').append(quote(value));
            builder = builder.addKeyValue(key, value);
        }
        builder.log(message.toString());
    }

    static String clean(Object value) {
        if (value == null) {
            return "-";
        }
        String text = CONTROL.matcher(value.toString()).replaceAll("_");
        return text.length() > MAX_VALUE ? text.substring(0, MAX_VALUE) + "…" : text;
    }

    private static String quote(String value) {
        if (value.isEmpty() || value.chars().anyMatch(c -> c == ' ' || c == '"' || c == '=')) {
            return '"' + value.replace("\"", "\\\"") + '"';
        }
        return value;
    }
}
