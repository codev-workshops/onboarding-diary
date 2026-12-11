package com.codev.diary.users;

import com.codev.diary.common.PageResponse;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.Role;
import com.codev.diary.security.RoleExpressions;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** User administration and scoped profile lookup endpoints. */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @PreAuthorize(RoleExpressions.MANAGER_OR_ADMIN)
    public PageResponse<UserProfileDto> list(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Long managerId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return userService.list(caller, role, active, managerId, q, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(RoleExpressions.ADMIN)
    public UserProfileDto create(@Valid @RequestBody CreateUserRequest request) {
        return userService.create(request);
    }

    @GetMapping("/{id}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public UserProfileDto get(@CurrentUser AuthenticatedUser caller, @PathVariable Long id) {
        return userService.get(caller, id);
    }

    @PutMapping("/{id}")
    @PreAuthorize(RoleExpressions.ADMIN)
    public UserProfileDto update(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest request) {
        return userService.update(id, request);
    }

    @PutMapping("/{id}/manager")
    @PreAuthorize(RoleExpressions.ADMIN)
    public UserProfileDto assignManager(
            @PathVariable Long id, @Valid @RequestBody AssignManagerRequest request) {
        return userService.assignManager(id, request);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize(RoleExpressions.ADMIN)
    public UserProfileDto updateStatus(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        return userService.updateStatus(caller, id, request);
    }

    @PostMapping("/{id}/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize(RoleExpressions.ADMIN)
    public void triggerPasswordReset(@PathVariable Long id) {
        userService.triggerPasswordReset(id);
    }
}
