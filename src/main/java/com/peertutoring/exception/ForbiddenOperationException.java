package com.peertutoring.exception;

/**
 * Thrown when an authenticated user attempts an action outside their ownership or role permissions (maps to HTTP 403).
 */
public class ForbiddenOperationException extends RuntimeException {
    public ForbiddenOperationException(String message) {
        super(message);
    }
}
