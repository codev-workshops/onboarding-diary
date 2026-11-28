package com.codev.onboardingdiary.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.codev.onboardingdiary.common.ApiError;
import com.codev.onboardingdiary.common.ApiErrorController;
import jakarta.servlet.RequestDispatcher;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ObservabilityUnitTest {

    @Test
    void requestIdIsSanitisedAndTruncated() {
        assertThat(RequestIdFilter.sanitize(null)).isNull();
        assertThat(RequestIdFilter.sanitize("abc-123")).isEqualTo("abc-123");
        assertThat(RequestIdFilter.sanitize("a<script>b\r\nc d")).isEqualTo("ascriptbcd");
        assertThat(RequestIdFilter.sanitize("x".repeat(100))).hasSize(RequestIdFilter.MAX_LENGTH);
        assertThat(RequestIdFilter.sanitize("<>!!")).isNull();
    }

    @Test
    void auditValuesCannotForgeLogLines() {
        assertThat(AuditLog.clean("evil\nevent=admin.user.created")).isEqualTo("evil_event=admin.user.created");
        assertThat(AuditLog.clean(null)).isEqualTo("-");
        assertThat(AuditLog.clean("y".repeat(200))).hasSize(101);
        assertThatThrownBy(() -> new AuditLog().info("x", "dangling")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void infoModeFollowsProfiles() {
        assertThat(AppInfoContributor.mode(List.of("prod"))).isEqualTo("production");
        assertThat(AppInfoContributor.mode(List.of("dev"))).isEqualTo("development");
        assertThat(AppInfoContributor.mode(List.of("test"))).isEqualTo("test");
        assertThat(AppInfoContributor.mode(List.of())).isEqualTo("default");
    }

    @Test
    void containerErrorsUseTheJsonContract() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/error");
        req.setAttribute(RequestIdFilter.ATTRIBUTE, "rid-1");
        req.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 400);
        req.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/api//bad;x");
        ApiError body = new ApiErrorController().error(req).getBody();
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.path()).isEqualTo("/api//bad;x");
        assertThat(body.requestId()).isEqualTo("rid-1");
        assertThat(body.fieldErrors()).isEmpty();

        MockHttpServletRequest other = new MockHttpServletRequest("GET", "/error");
        assertThat(new ApiErrorController().error(other).getBody().status()).isEqualTo(500);
        other.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
        assertThat(new ApiErrorController().error(other).getBody().message()).isEqualTo("Resource not found");
        other.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 413);
        assertThat(new ApiErrorController().error(other).getBody().error()).isEqualTo("Payload Too Large");
    }
}
