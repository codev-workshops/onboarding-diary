package com.codev.onboardingdiary.entry;

import com.codev.onboardingdiary.common.AuditedEntity;
import com.codev.onboardingdiary.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import java.time.LocalDate;

/** Common state of every diary entry: the owning recruit, the business date and tags. */
@MappedSuperclass
public abstract class DiaryEntry extends AuditedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recruit_id", nullable = false, updatable = false)
    private User recruit;

    @Column(length = 330)
    private String tags;

    public abstract LocalDate getEntryDate();

    public User getRecruit() {
        return recruit;
    }

    public void setRecruit(User recruit) {
        this.recruit = recruit;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }
}
