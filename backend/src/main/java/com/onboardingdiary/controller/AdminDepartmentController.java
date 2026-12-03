package com.onboardingdiary.controller;

import com.onboardingdiary.dto.AdminDepartmentResponse;
import com.onboardingdiary.dto.CreateDepartmentRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.UpdateDepartmentRequest;
import com.onboardingdiary.service.DepartmentAdminService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/departments")
@RequiredArgsConstructor
public class AdminDepartmentController {

    private final DepartmentAdminService departmentAdminService;

    @GetMapping
    public PageResponse<AdminDepartmentResponse> list(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "active", required = false) Boolean active,
            Pageable pageable
    ) {
        return departmentAdminService.list(query, active, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminDepartmentResponse create(@Valid @RequestBody CreateDepartmentRequest request) {
        return departmentAdminService.create(request);
    }

    @PatchMapping("/{id}")
    public AdminDepartmentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDepartmentRequest request) {
        return departmentAdminService.update(id, request);
    }

    @PostMapping("/{id}/deactivate")
    public AdminDepartmentResponse deactivate(@PathVariable UUID id) {
        return departmentAdminService.setActive(id, false);
    }

    @PostMapping("/{id}/reactivate")
    public AdminDepartmentResponse reactivate(@PathVariable UUID id) {
        return departmentAdminService.setActive(id, true);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        departmentAdminService.delete(id);
    }
}
