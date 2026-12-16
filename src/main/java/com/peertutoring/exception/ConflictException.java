package com.peertutoring.exception;

/**
 * Thrown on business-rule or concurrency conflicts such as duplicate emails or double bookings (maps to HTTP 409).
 */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
