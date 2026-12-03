package com.onboardingdiary.export;

import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.dto.AdditionalNoteResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AdditionalNoteCsvExporter {

    public byte[] export(List<AdditionalNoteResponse> notes, boolean includeRecruitColumn) {
        StringBuilder sb = new StringBuilder();
        if (includeRecruitColumn) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Recruit", "Title", "Tags", "Status", "Content"
            )));
        } else {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Title", "Tags", "Status", "Content"
            )));
        }

        for (AdditionalNoteResponse note : notes) {
            String date = note.entryDate() != null ? note.entryDate().toString() : "";
            String tags = note.tags() != null ? String.join(", ", note.tags()) : "";
            String status = formatStatus(note.status());
            if (includeRecruitColumn) {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        note.ownerName() != null ? note.ownerName() : "",
                        note.title(),
                        tags,
                        status,
                        note.content()
                )));
            } else {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        note.title(),
                        tags,
                        status,
                        note.content()
                )));
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String formatStatus(NoteStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case PRIVATE -> "Private";
            case SHARED_WITH_MANAGER -> "Shared";
            case CLOSED -> "Closed";
        };
    }
}
