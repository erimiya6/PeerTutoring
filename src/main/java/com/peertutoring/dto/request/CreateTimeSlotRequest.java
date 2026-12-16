package com.peertutoring.dto.request;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Payload for a tutor to publish a future availability window in UTC.
 */
public record CreateTimeSlotRequest(
        @NotNull(message = "Start time is required.")
        Instant startTime,

        @NotNull(message = "End time is required.")
        Instant endTime
) {
}
