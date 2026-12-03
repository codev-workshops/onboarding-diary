package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.onboardingdiary.domain.AdminNotification;
import com.onboardingdiary.domain.AdminNotificationType;
import com.onboardingdiary.exception.ApiException;
import com.onboardingdiary.repository.AdminNotificationRepository;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
class MailGatewayGreenMailTest {

    private static final int PORT = freePort();
    private static final GreenMail GREEN_MAIL = new GreenMail(new ServerSetup(PORT, "127.0.0.1", ServerSetup.PROTOCOL_SMTP))
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("mailer", "mail-secret"));

    static {
        GREEN_MAIL.start();
    }

    @DynamicPropertySource
    static void mailProperties(DynamicPropertyRegistry registry) {
        // Own in-memory DB: this context's properties differ from the shared test context.
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:mem:mail-gateway-test;MODE=STRICT;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
        registry.add("app.mail.host", () -> "127.0.0.1");
        registry.add("app.mail.port", () -> PORT);
        registry.add("app.mail.security", () -> "NONE");
        registry.add("app.mail.username", () -> "mailer");
        registry.add("app.mail.password", () -> "mail-secret");
        registry.add("app.mail.from-address", () -> "noreply@onboardingdiary.local");
        registry.add("app.mail.from-name", () -> "Diary Robot");
        registry.add("app.public-base-url", () -> "http://localhost:5173/");
    }

    @AfterAll
    static void stopServer() {
        GREEN_MAIL.stop();
    }

    @Autowired
    private MailGateway mailGateway;

    @Autowired
    private SmtpHealthMonitor healthMonitor;

    @Autowired
    private AdminNotificationRepository notificationRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void reset() throws Exception {
        ensureServerRunning();
        GREEN_MAIL.purgeEmailFromAllMailboxes();
        healthMonitor.check();
        notificationRepository.deleteAll();
    }

    @Test
    void sendNowDeliversMultipartMailWithConfiguredSender() throws Exception {
        mailGateway.sendNow(mail("nadia@example.com"), "could not send");

        MimeMessage[] received = GREEN_MAIL.getReceivedMessages();
        assertThat(received).hasSize(1);
        MimeMessage message = received[0];
        assertThat(message.getSubject()).isEqualTo("Hello");
        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("noreply@onboardingdiary.local");
        assertThat(from.getPersonal()).isEqualTo("Diary Robot");
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("nadia@example.com");
        assertThat(message.getContentType()).startsWith("multipart/");
        assertThat(mailGateway.availablePermits()).isEqualTo(MailGateway.SEND_PERMITS);
        assertThat(notificationRepository.count()).isZero();
    }

    @Test
    void sendNowFailureReturns503AndCommitsNotificationDespiteRollback() {
        GREEN_MAIL.stop();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status ->
                mailGateway.sendNow(mail("nadia@example.com"), "We couldn't send your email."))
        ).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(ex.getCode()).isEqualTo("EMAIL_DELIVERY_FAILED");
            assertThat(ex.getMessage()).isEqualTo("We couldn't send your email.");
        });

        assertThat(notificationRepository.findAll())
                .singleElement()
                .satisfies(n -> {
                    assertThat(n.getType()).isEqualTo(AdminNotificationType.EMAIL_DELIVERY_FAILURE);
                    assertThat(n.getDescription())
                            .contains("Test email to nadia@example.com via 127.0.0.1:" + PORT + " failed")
                            .doesNotContain("mail-secret");
                });
        assertThat(mailGateway.availablePermits()).isEqualTo(MailGateway.SEND_PERMITS);
    }

    @Test
    void sendAfterCommitDeliversOnlyAfterCommit() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            mailGateway.sendAfterCommit(mail("committed@example.com"));
            assertThat(GREEN_MAIL.getReceivedMessages()).isEmpty();
        });
        await().atMost(Duration.ofSeconds(10)).until(() -> GREEN_MAIL.getReceivedMessages().length == 1);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            mailGateway.sendAfterCommit(mail("rolledback@example.com"));
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);

        mailGateway.sendAfterCommit(mail("no-transaction@example.com"));
        await().atMost(Duration.ofSeconds(10)).until(() -> GREEN_MAIL.getReceivedMessages().length == 2);
        assertThat(GREEN_MAIL.getReceivedMessages())
                .extracting(m -> m.getAllRecipients()[0].toString())
                .containsExactlyInAnyOrder("committed@example.com", "no-transaction@example.com");
    }

    @Test
    void sendAfterCommitFailureRecordsNotificationWithoutThrowing() {
        GREEN_MAIL.stop();
        mailGateway.sendAfterCommit(mail("reset@example.com"));
        await().atMost(Duration.ofSeconds(40)).until(() -> notificationRepository.count() == 1);
        AdminNotification n = notificationRepository.findAll().get(0);
        assertThat(n.getType()).isEqualTo(AdminNotificationType.EMAIL_DELIVERY_FAILURE);
        assertThat(n.getDescription()).contains("reset@example.com");
    }

    @Test
    void healthMonitorNotifiesOnlyOnChangeToFailedAndClearsOnRecovery() throws Exception {
        assertThat(healthMonitor.currentStatus().status()).isEqualTo(SmtpStatus.State.OK);
        assertThat(healthMonitor.currentStatus().lastCheckedAt()).isNotNull();

        GREEN_MAIL.stop();
        SmtpStatus failed = healthMonitor.check();
        assertThat(failed.status()).isEqualTo(SmtpStatus.State.FAILED);
        assertThat(failed.message()).isNotBlank().doesNotContain("mail-secret");
        healthMonitor.check();
        healthMonitor.check();
        assertThat(notificationRepository.findAll())
                .singleElement()
                .satisfies(n -> {
                    assertThat(n.getType()).isEqualTo(AdminNotificationType.SMTP_CONNECTIVITY_FAILURE);
                    assertThat(n.getDescription()).startsWith("Cannot connect to SMTP server 127.0.0.1:" + PORT);
                });

        // While the last check failed, sendNow fails fast (probe at most once per minute) and records a delivery failure.
        assertThatThrownBy(() -> mailGateway.sendNow(mail("fast@example.com"), "down"))
                .isInstanceOf(ApiException.class);
        assertThat(notificationRepository.findAll())
                .filteredOn(n -> n.getType() == AdminNotificationType.EMAIL_DELIVERY_FAILURE)
                .singleElement()
                .satisfies(n -> assertThat(n.getDescription()).contains("latest connectivity check failed"));

        ensureServerRunning();
        assertThat(healthMonitor.check().status()).isEqualTo(SmtpStatus.State.OK);
        assertThat(healthMonitor.currentStatus().message()).isNull();

        GREEN_MAIL.stop();
        healthMonitor.check();
        assertThat(notificationRepository.findAll())
                .filteredOn(n -> n.getType() == AdminNotificationType.SMTP_CONNECTIVITY_FAILURE)
                .hasSize(2);
    }

    private static OutgoingMail mail(String to) {
        return new OutgoingMail(to, "Hello", "Plain body", "<p>HTML body</p>", "Test email");
    }

    private static void ensureServerRunning() {
        if (!GREEN_MAIL.isRunning()) {
            GREEN_MAIL.start();
        }
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
