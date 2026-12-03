package com.onboardingdiary.repository;

import com.onboardingdiary.domain.AdditionalNote;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AdditionalNoteRepository extends JpaRepository<AdditionalNote, UUID>, JpaSpecificationExecutor<AdditionalNote> {
}
