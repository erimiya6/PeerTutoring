package com.peertutoring.dto.response;

/**
 * Returned after successful registration or login with a Bearer JWT access token.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        UserResponse user
) {
}
