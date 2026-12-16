package com.peertutoring.service;

import com.peertutoring.dto.response.NotificationResponse;
import com.peertutoring.entity.User;

import java.util.List;

/**
 * Manages creation, retrieval, and read-tracking of user notifications.
 */
public interface NotificationService {

    void notifyUser(User recipient, String message);

    List<NotificationResponse> getMyNotifications(Long currentUserId);

    List<NotificationResponse> getMyUnreadNotifications(Long currentUserId);

    NotificationResponse markAsRead(Long currentUserId, Long notificationId);
}
