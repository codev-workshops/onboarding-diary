package com.codev.diary.reports;

import static org.assertj.core.api.Assertions.assertThat;

import com.codev.diary.feedback.AnonymousFeedbackSummaryDto;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CsvFormatterTest {

    @Test
    void escapesNullEmptyPlainAndSpecialCharacters() {
        assertThat(CsvFormatter.escapeText(null)).isEmpty();
        assertThat(CsvFormatter.escapeText("")).isEmpty();
        assertThat(CsvFormatter.escapeText("Alice Smith")).isEqualTo("Alice Smith");
        assertThat(CsvFormatter.escapeText("Smith, Alice")).isEqualTo("\"Smith, Alice\"");
        assertThat(CsvFormatter.escapeText("Say \"hi\"")).isEqualTo("\"Say \"\"hi\"\"\"");
        assertThat(CsvFormatter.escapeText("Line1\nLine2")).isEqualTo("\"Line1\nLine2\"");
    }

    @Test
    void neutralizesSpreadsheetFormulaInjectionPrefixes() {
        assertThat(CsvFormatter.escapeText("=1+1")).isEqualTo("'=1+1");
        assertThat(CsvFormatter.escapeText("+SUM(A1:A2)")).isEqualTo("'+SUM(A1:A2)");
        assertThat(CsvFormatter.escapeText("-2+3")).isEqualTo("'-2+3");
        assertThat(CsvFormatter.escapeText("@cmd")).isEqualTo("'@cmd");
        assertThat(CsvFormatter.escapeText("\t=1+1")).isEqualTo("'\t=1+1");
        assertThat(CsvFormatter.escapeText("\r=1+1")).isEqualTo("\"'\r=1+1\"");
    }

    @Test
    void formatsTypedValues() {
        assertThat(CsvFormatter.formatValue(null)).isEmpty();
        assertThat(CsvFormatter.formatValue(42)).isEqualTo("42");
        assertThat(CsvFormatter.formatValue(true)).isEqualTo("true");
        assertThat(CsvFormatter.formatValue(LocalDate.of(2026, 3, 15))).isEqualTo("2026-03-15");
        assertThat(CsvFormatter.formatValue("=SUM(A1)")).isEqualTo("'=SUM(A1)");
    }

    @ParameterizedTest
    @CsvSource({
        "0, 0-2d",
        "2, 0-2d",
        "3, 3-7d",
        "7, 3-7d",
        "8, 8+d",
        "30, 8+d"
    })
    void computesExpectedAgeBuckets(long daysAgo, String expectedBucket) {
        Instant now = Instant.parse("2026-06-15T12:00:00Z");
        Instant createdAt = now.minus(daysAgo, ChronoUnit.DAYS);
        assertThat(ReportService.ageBucketFor(createdAt, now)).isEqualTo(expectedBucket);
    }

    @Test
    void wantsCsvHandlesAcceptHeaderVariations() {
        assertThat(ReportController.wantsCsv(null)).isFalse();
        assertThat(ReportController.wantsCsv("   ")).isFalse();
        assertThat(ReportController.wantsCsv("*/*")).isFalse();
        assertThat(ReportController.wantsCsv("application/json")).isFalse();
        assertThat(ReportController.wantsCsv("application/*")).isFalse();
        assertThat(ReportController.wantsCsv("application/json, text/csv;q=0.5")).isFalse();
        assertThat(ReportController.wantsCsv("text/csv")).isTrue();
        assertThat(ReportController.wantsCsv("text/*")).isTrue();
        assertThat(ReportController.wantsCsv("text/*, application/json;q=0.5")).isTrue();
        assertThat(ReportController.wantsCsv("text/csv;charset=utf-8")).isTrue();
        assertThat(ReportController.wantsCsv("text/csv, application/json;q=0.5")).isTrue();
        assertThat(ReportController.wantsCsv("text/csv, */*;q=0.8")).isTrue();
    }

    @Test
    void formatFeedbackExcludesAnonymousSummaryComments() {
        FeedbackReportResponse report = new FeedbackReportResponse(
                null,
                null,
                null,
                List.of(new FeedbackSummaryItem(10L, "Riley Recruit", "riley@test", 2, 1, 4.0)),
                new AnonymousFeedbackSummaryDto(true, 3, 4, 1L, 1L, 5.0, List.of("Private anonymous comment")));

        String csv = CsvFormatter.formatFeedback(report);
        assertThat(csv)
                .startsWith("recruitId,fullName,email,feedbackCount,ratedFeedbackCount,averageRating\r\n")
                .contains("10,Riley Recruit,riley@test,2,1,4.0\r\n")
                .doesNotContain("Private anonymous comment");
    }
}
