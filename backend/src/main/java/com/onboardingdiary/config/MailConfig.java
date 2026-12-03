package com.onboardingdiary.config;

import com.onboardingdiary.service.SmtpTransport;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSenderImpl;

@Configuration
public class MailConfig {

    @Bean
    @ConfigurationProperties(prefix = "app.mail")
    public MailProperties mailProperties(@Value("${app.public-base-url:}") String publicBaseUrl) {
        MailProperties properties = new MailProperties();
        properties.setPublicBaseUrl(publicBaseUrl);
        return properties;
    }

    @Bean
    public SmtpTransport smtpTransport(MailProperties properties) {
        return new SmtpTransport(properties.isConfigured() ? buildSender(properties) : null);
    }

    static JavaMailSenderImpl buildSender(MailProperties p) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(p.getHost().trim());
        sender.setPort(p.effectivePort());
        sender.setUsername(p.getUsername());
        sender.setPassword(p.getPassword());
        sender.setDefaultEncoding("UTF-8");
        String timeout = String.valueOf(MailProperties.TIMEOUT.toMillis());
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.connectiontimeout", timeout);
        props.put("mail.smtp.timeout", timeout);
        props.put("mail.smtp.writetimeout", timeout);
        switch (p.getSecurity()) {
            case SSL -> props.put("mail.smtp.ssl.enable", "true");
            case STARTTLS -> {
                props.put("mail.smtp.starttls.enable", "true");
                props.put("mail.smtp.starttls.required", "true");
            }
            case NONE -> { }
        }
        return sender;
    }
}
