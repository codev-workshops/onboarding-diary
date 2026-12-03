package com.onboardingdiary.export;

import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.dto.FeedbackResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class FeedbackCsvExporter {

    public byte[] export(List<FeedbackResponse> items, boolean includeRecruitColumn) {
        StringBuilder sb = new StringBuilder();
        if (includeRecruitColumn) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Recruit", "Subject", "Type", "Status", "Details"
            )));
        } else {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Subject", "Type", "Status", "Details"
            )));
        }

        for (FeedbackResponse item : items) {
            String date = item.entryDate() != null ? item.entryDate().toString() : "";
            String type = formatType(item.type());
            String status = formatStatus(item.status());
            if (includeRecruitColumn) {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        item.ownerName() != null ? item.ownerName() : "",
                        item.subject(),
                        type,
                        status,
                        item.details()
                )));
            } else {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        item.subject(),
                        type,
                        status,
                        item.details()
                )));
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String formatStatus(FeedbackStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case DRAFT -> "Draft";
            case SUBMITTED -> "Submitted";
            case CLOSED -> "Closed";
        };
    }

    private String formatType(FeedbackType type) {
        if (type == null) {
            return "";
        }
        return switch (type) {
            case POSITIVE -> "Positive";
            case SUGGESTION -> "Suggestion";
            case CONCERN -> "Concern";
        };
    }
}
