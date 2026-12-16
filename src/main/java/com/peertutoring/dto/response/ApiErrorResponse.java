package com.peertutoring.dto.response;

import java.time.Instant;
import java.util.Map;

/**
 * Standard JSON error payload returned by {@link com.peertutoring.exception.GlobalExceptionHandler}.
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        Map<String, String> validationErrors
) {
    public ApiErrorResponse(Instant timestamp, int status, String error, String message) {
        this(timestamp, status, error, message, null);
    }
}
