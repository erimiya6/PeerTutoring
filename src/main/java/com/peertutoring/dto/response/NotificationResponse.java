package com.peertutoring.dto.response;

import com.peertutoring.entity.Notification;

import java.time.Instant;

/**
 * API representation of an in-app notification for a user.
 */
public record NotificationResponse(
        Long id,
        String message,
        boolean read,
        Instant createdAt
) {
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt()
        );
    }
}
