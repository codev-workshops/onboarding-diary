package com.codev.onboardingdiary.user;

import com.codev.onboardingdiary.common.PageResponse;
import com.codev.onboardingdiary.security.CurrentUser;
import com.codev.onboardingdiary.user.dto.AdminUserCreateRequest;
import com.codev.onboardingdiary.user.dto.AdminUserUpdateRequest;
import com.codev.onboardingdiary.user.dto.ManagerAssignRequest;
import com.codev.onboardingdiary.user.dto.ManagerOption;
import com.codev.onboardingdiary.user.dto.PasswordResetRequest;
import com.codev.onboardingdiary.user.dto.StatusRequest;
import com.codev.onboardingdiary.user.dto.UserResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminUserService service;

    public AdminUserController(AdminUserService service) {
        this.service = service;
    }

    @GetMapping("/users")
    public PageResponse<UserResponse> list(@RequestParam(required = false) Role role,
                                           @RequestParam(required = false) Boolean enabled,
                                           @RequestParam(required = false) Boolean unassigned,
                                           @RequestParam(required = false) String q,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size,
                                           @RequestParam(required = false) String sort) {
        return service.list(role, enabled, unassigned, q, page, size, sort);
    }

    @GetMapping("/users/{id}")
    public UserResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping("/users")
    public ResponseEntity<UserResponse> create(@Valid @RequestBody AdminUserCreateRequest req) {
        UserResponse created = service.create(req, CurrentUser.get());
        return ResponseEntity.created(URI.create("/api/admin/users/" + created.id())).body(created);
    }

    @PutMapping("/users/{id}")
    public UserResponse update(@PathVariable Long id, @Valid @RequestBody AdminUserUpdateRequest req) {
        return service.update(id, req, CurrentUser.get());
    }

    @PutMapping("/users/{id}/manager")
    public UserResponse assignManager(@PathVariable Long id, @RequestBody ManagerAssignRequest req) {
        return service.assignManager(id, req.managerId(), CurrentUser.get());
    }

    @PutMapping("/users/{id}/status")
    public UserResponse setStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest req) {
        return service.setEnabled(id, req.enabled(), CurrentUser.get());
    }

    @PutMapping("/users/{id}/password")
    public ResponseEntity<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody PasswordResetRequest req) {
        service.resetPassword(id, req.newPassword(), CurrentUser.get());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id, CurrentUser.get());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/managers")
    public List<ManagerOption> managers() {
        return service.managers();
    }
}
