package com.peertutoring.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Payload submitted by a learner to request a tutoring session in an available time slot.
 */
public record CreateSessionRequest(
        @NotBlank(message = "Topic is required.")
        @Size(min = 3, max = 200, message = "Topic must be between 3 and 200 characters.")
        String topic,

        @Size(max = 500, message = "Learning goal must not exceed 500 characters.")
        String learningGoal
) {
}
