package com.peertutoring.dto.response;

import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;

import java.time.Instant;

/**
 * Public-safe projection of {@link User} (never includes the password hash).
 */
public record UserResponse(
        Long id,
        String name,
        String email,
        Role role,
        Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getCreatedAt()
        );
    }
}
