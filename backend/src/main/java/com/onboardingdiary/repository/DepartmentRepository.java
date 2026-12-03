package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Department;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {
    List<Department> findByActiveTrueOrderByNameAsc();

    Optional<Department> findByCode(String code);
}
