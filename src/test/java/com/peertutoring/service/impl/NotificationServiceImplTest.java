package com.peertutoring.service.impl;

import com.peertutoring.dto.response.NotificationResponse;
import com.peertutoring.entity.Notification;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.exception.ForbiddenOperationException;
import com.peertutoring.exception.ResourceNotFoundException;
import com.peertutoring.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    @Test
    void getNotificationsAndUnreadReturnMappedResponses() {
        User user = createUser(1L, "Student A");
        Notification unread = new Notification(user, "Session accepted");
        ReflectionTestUtils.setField(unread, "id", 10L);

        when(notificationRepository.findByRecipientIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(unread));
        when(notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(1L)).thenReturn(List.of(unread));

        List<NotificationResponse> all = notificationService.getMyNotifications(1L);
        List<NotificationResponse> unreadList = notificationService.getMyUnreadNotifications(1L);

        assertThat(all).hasSize(1);
        assertThat(all.get(0).read()).isFalse();
        assertThat(unreadList).hasSize(1);
    }

    @Test
    void markAsReadSucceedsForOwnerAndRejectsOtherUsers() {
        User owner = createUser(1L, "Student A");
        Notification notification = new Notification(owner, "Session accepted");
        ReflectionTestUtils.setField(notification, "id", 10L);

        when(notificationRepository.findById(10L)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> notificationService.markAsRead(2L, 10L))
                .isInstanceOf(ForbiddenOperationException.class);

        NotificationResponse updated = notificationService.markAsRead(1L, 10L);
        assertThat(updated.read()).isTrue();
        verify(notificationRepository).save(notification);
    }

    @Test
    void markAsReadThrowsNotFoundForUnknownId() {
        when(notificationRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.markAsRead(1L, 999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private User createUser(Long id, String name) {
        User user = new User(name, "student@example.com", "hashed", Role.LEARNER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
