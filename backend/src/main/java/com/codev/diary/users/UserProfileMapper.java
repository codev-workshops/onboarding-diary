package com.codev.diary.users;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Builds {@link UserProfileDto}s, resolving the manager's name. */
@Component
@Transactional(readOnly = true)
public class UserProfileMapper {

    private final UserRepository userRepository;

    public UserProfileMapper(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserProfileDto toDto(User user) {
        String managerName = user.getManagerId() == null
                ? null
                : userRepository.findById(user.getManagerId()).map(User::getFullName).orElse(null);
        return new UserProfileDto(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getManagerId(),
                managerName,
                user.getStartDate(),
                user.isActive(),
                user.isMustChangePassword());
    }
}
