package com.peertutoring.service.impl;

import com.peertutoring.dto.response.NotificationResponse;
import com.peertutoring.entity.Notification;
import com.peertutoring.entity.User;
import com.peertutoring.exception.ForbiddenOperationException;
import com.peertutoring.exception.ResourceNotFoundException;
import com.peertutoring.repository.NotificationRepository;
import com.peertutoring.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Implements private per-user notifications and ownership-checked read updates.
 */
@Service
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationServiceImpl(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Override
    @Transactional
    public void notifyUser(User recipient, String message) {
        notificationRepository.save(new Notification(recipient, message));
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> getMyNotifications(Long currentUserId) {
        return notificationRepository.findByRecipientIdOrderByCreatedAtDesc(currentUserId)
                .stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> getMyUnreadNotifications(Long currentUserId) {
        return notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(currentUserId)
                .stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @Override
    @Transactional
    public NotificationResponse markAsRead(Long currentUserId, Long notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found with id: " + notificationId));

        if (!notification.getRecipient().getId().equals(currentUserId)) {
            throw new ForbiddenOperationException("You do not have permission to modify another user's notification.");
        }

        notification.markAsRead();
        Notification saved = notificationRepository.save(notification);
        return NotificationResponse.from(saved);
    }
}
