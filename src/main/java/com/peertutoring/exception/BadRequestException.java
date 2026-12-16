package com.peertutoring.exception;

/**
 * Thrown when client input violates domain validation rules (maps to HTTP 400).
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
