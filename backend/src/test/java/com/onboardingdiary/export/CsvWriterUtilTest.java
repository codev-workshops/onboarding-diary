package com.onboardingdiary.export;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvWriterUtilTest {

    @Test
    void neutralizesFormulaInjectionPrefixes() {
        assertThat(CsvWriterUtil.escapeCell("=SUM(A1:A2)")).isEqualTo("'=SUM(A1:A2)");
        assertThat(CsvWriterUtil.escapeCell("+cmd|' /C calc'!A0")).isEqualTo("'+cmd|' /C calc'!A0");
        assertThat(CsvWriterUtil.escapeCell("-1+1")).isEqualTo("'-1+1");
        assertThat(CsvWriterUtil.escapeCell("@SUM(1,2)")).isEqualTo("\"'@SUM(1,2)\"");
        assertThat(CsvWriterUtil.escapeCell("\t=1+1")).isEqualTo("'\t=1+1");
        assertThat(CsvWriterUtil.escapeCell("\r=1+1")).isEqualTo("\"'\r=1+1\"");
    }

    @Test
    void escapesCommasQuotesNewlinesNullsAndUtf8() {
        assertThat(CsvWriterUtil.escapeCell(null)).isEqualTo("");
        assertThat(CsvWriterUtil.escapeCell("")).isEqualTo("");
        assertThat(CsvWriterUtil.escapeCell("plain")).isEqualTo("plain");
        assertThat(CsvWriterUtil.escapeCell("a, b")).isEqualTo("\"a, b\"");
        assertThat(CsvWriterUtil.escapeCell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvWriterUtil.escapeCell("line1\nline2")).isEqualTo("\"line1\nline2\"");
        assertThat(CsvWriterUtil.escapeCell("Café 日本語")).isEqualTo("Café 日本語");
        assertThat(CsvWriterUtil.toRow(Arrays.asList("a", null, "b,c")))
                .isEqualTo("a,,\"b,c\"\r\n");
    }

    @Test
    void combinedExporterFormatsHeadersAndLabels() {
        assertThat(CombinedReportCsvExporter.HEADERS).containsExactly(
                "Entry Type", "Date", "Recruit", "Title / Subject",
                "Category / Type / Severity", "Priority", "Status",
                "Details / Content", "Tags / Resolution Notes"
        );
        String emptyCsv = new String(new CombinedReportCsvExporter().export(
                List.of(), List.of(), List.of(), List.of()
        ));
        assertThat(emptyCsv).startsWith(
                "Entry Type,Date,Recruit,Title / Subject,Category / Type / Severity,Priority,Status,Details / Content,Tags / Resolution Notes\r\n"
        );
    }
}
