package com.onboardingdiary.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "additional_notes")
@Getter
@Setter
@NoArgsConstructor
public class AdditionalNote extends OwnedDiaryEntry {

    @Column(name = "title", length = 200, nullable = false)
    private String title;

    @Column(name = "content", length = 10000, nullable = false)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private NoteStatus status = NoteStatus.PRIVATE;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "note_tags", joinColumns = @JoinColumn(name = "note_id"))
    @Column(name = "tag", length = 30, nullable = false)
    @BatchSize(size = 50)
    private Set<String> tags = new LinkedHashSet<>();
}
