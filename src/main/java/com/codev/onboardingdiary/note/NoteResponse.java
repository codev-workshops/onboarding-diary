package com.codev.onboardingdiary.note;

import com.codev.onboardingdiary.common.TagUtils;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record NoteResponse(Long id, Long recruitId, String title, String content, LocalDate noteDate, boolean pinned,
                           List<String> tags, Instant createdAt, Instant updatedAt, int version) {

    public static NoteResponse of(GeneralNote n) {
        return new NoteResponse(n.getId(), n.getRecruit().getId(), n.getTitle(), n.getContent(), n.getNoteDate(),
                n.isPinned(), TagUtils.toList(n.getTags()), n.getCreatedAt(), n.getUpdatedAt(), n.getVersion());
    }
}
