package com.onboardingdiary.repository;

import com.onboardingdiary.domain.TaskCategory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskCategoryRepository extends JpaRepository<TaskCategory, UUID> {
    List<TaskCategory> findByActiveTrueOrderByNameAsc();

    Optional<TaskCategory> findByCode(String code);
}
