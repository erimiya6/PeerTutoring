package com.peertutoring.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Set;

/**
 * Payload for creating or updating a tutor's teaching profile.
 */
public record TutorProfileRequest(
        @NotBlank(message = "Bio is required.")
        @Size(min = 10, max = 1000, message = "Bio must be between 10 and 1000 characters.")
        String bio,

        Set<Long> subjectIds
) {
}
