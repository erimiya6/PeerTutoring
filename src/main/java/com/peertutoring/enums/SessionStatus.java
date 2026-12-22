package com.peertutoring.enums;

/**
 * Lifecycle states of a tutoring session request, with explicit valid transitions.
 */
public enum SessionStatus {
    PENDING,
    CONFIRMED,
    DECLINED,
    CANCELLED,
    COMPLETED;

    public boolean canTransitionTo(SessionStatus target) {
        return switch (this) {
            case PENDING -> target == CONFIRMED || target == DECLINED || target == CANCELLED;
            case CONFIRMED -> target == CANCELLED || target == COMPLETED;
            case DECLINED, CANCELLED, COMPLETED -> false;
        };
    }
}
