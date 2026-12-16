package com.peertutoring.dto.request;

import jakarta.validation.constraints.NotNull;

import java.util.Set;

/**
 * Payload for replacing the set of subjects a tutor teaches.
 */
public record UpdateTutorSubjectsRequest(
        @NotNull(message = "subjectIds is required.")
        Set<Long> subjectIds
) {
}
