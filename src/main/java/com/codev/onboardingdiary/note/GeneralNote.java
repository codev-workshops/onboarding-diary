package com.codev.onboardingdiary.note;

import com.codev.onboardingdiary.entry.DiaryEntry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "general_notes")
public class GeneralNote extends DiaryEntry {

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 10000)
    private String content;

    @Column(name = "note_date", nullable = false)
    private LocalDate noteDate;

    @Column(nullable = false)
    private boolean pinned;

    @Override
    public LocalDate getEntryDate() {
        return noteDate;
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public LocalDate getNoteDate() { return noteDate; }
    public void setNoteDate(LocalDate noteDate) { this.noteDate = noteDate; }
    public boolean isPinned() { return pinned; }
    public void setPinned(boolean pinned) { this.pinned = pinned; }
}
