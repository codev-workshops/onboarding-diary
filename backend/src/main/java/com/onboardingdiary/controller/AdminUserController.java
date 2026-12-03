package com.onboardingdiary.controller;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.AdminUpdateUserRequest;
import com.onboardingdiary.dto.AdminUserResponse;
import com.onboardingdiary.dto.DisableUserRequest;
import com.onboardingdiary.dto.EnableUserRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.service.AdminUserService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @GetMapping
    public PageResponse<AdminUserResponse> listUsers(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "role", required = false) List<UserRole> roles,
            @RequestParam(name = "status", required = false) List<AccountStatus> statuses,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            Pageable pageable
    ) {
        return adminUserService.listUsers(query, roles, statuses, departmentId, pageable);
    }

    @PatchMapping("/{id}")
    public AdminUserResponse updateUser(
            @PathVariable UUID id,
            @Valid @RequestBody AdminUpdateUserRequest request
    ) {
        return adminUserService.updateUser(id, request);
    }

    @PostMapping("/{id}/disable")
    public AdminUserResponse disableUser(
            @PathVariable UUID id,
            @Valid @RequestBody DisableUserRequest request
    ) {
        return adminUserService.disableUser(id, request);
    }

    @PostMapping("/{id}/enable")
    public AdminUserResponse enableUser(
            @PathVariable UUID id,
            @Valid @RequestBody EnableUserRequest request
    ) {
        return adminUserService.enableUser(id, request);
    }
}
