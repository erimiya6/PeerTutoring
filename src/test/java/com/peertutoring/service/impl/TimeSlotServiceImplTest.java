package com.peertutoring.service.impl;

import com.peertutoring.dto.request.CreateTimeSlotRequest;
import com.peertutoring.dto.response.TimeSlotResponse;
import com.peertutoring.entity.SessionRequest;
import com.peertutoring.entity.TimeSlot;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.enums.SessionStatus;
import com.peertutoring.exception.BadRequestException;
import com.peertutoring.exception.ConflictException;
import com.peertutoring.exception.ForbiddenOperationException;
import com.peertutoring.repository.SessionRequestRepository;
import com.peertutoring.repository.TimeSlotRepository;
import com.peertutoring.repository.TutorProfileRepository;
import com.peertutoring.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimeSlotServiceImplTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T08:00:00Z");

    @Mock
    private TimeSlotRepository timeSlotRepository;

    @Mock
    private TutorProfileRepository tutorProfileRepository;

    @Mock
    private SessionRequestRepository sessionRequestRepository;

    @Mock
    private NotificationService notificationService;

    private TimeSlotServiceImpl timeSlotService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        timeSlotService = new TimeSlotServiceImpl(
                timeSlotRepository,
                tutorProfileRepository,
                sessionRequestRepository,
                notificationService,
                fixedClock
        );
    }

    @Test
    void createSlotSucceedsForValidFutureRange() {
        TutorProfile profile = createTutorProfile(1L, 10L, "Rahul");
        Instant start = FIXED_NOW.plusSeconds(7200);
        Instant end = FIXED_NOW.plusSeconds(10800);

        when(tutorProfileRepository.findByUserIdForUpdate(1L)).thenReturn(Optional.of(profile));
        when(timeSlotRepository.existsOverlappingSlot(10L, start, end)).thenReturn(false);
        when(timeSlotRepository.save(any(TimeSlot.class))).thenAnswer(inv -> {
            TimeSlot slot = inv.getArgument(0);
            ReflectionTestUtils.setField(slot, "id", 50L);
            return slot;
        });

        TimeSlotResponse response = timeSlotService.createSlot(1L, new CreateTimeSlotRequest(start, end));

        assertThat(response.id()).isEqualTo(50L);
        assertThat(response.tutorProfileId()).isEqualTo(10L);
        assertThat(response.available()).isTrue();
    }

    @Test
    void createSlotRejectsPastStartTime() {
        Instant pastStart = FIXED_NOW.minusSeconds(60);
        Instant end = FIXED_NOW.plusSeconds(3600);

        assertThatThrownBy(() -> timeSlotService.createSlot(1L, new CreateTimeSlotRequest(pastStart, end)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("future");

        verify(timeSlotRepository, never()).save(any());
    }

    @Test
    void createSlotRejectsEndBeforeOrEqualToStart() {
        Instant start = FIXED_NOW.plusSeconds(3600);

        assertThatThrownBy(() -> timeSlotService.createSlot(1L, new CreateTimeSlotRequest(start, start)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("after start time");

        assertThatThrownBy(() -> timeSlotService.createSlot(1L, new CreateTimeSlotRequest(start, start.minusSeconds(60))))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createSlotRejectsOverlappingSlot() {
        TutorProfile profile = createTutorProfile(1L, 10L, "Rahul");
        Instant start = FIXED_NOW.plusSeconds(7200);
        Instant end = FIXED_NOW.plusSeconds(10800);

        when(tutorProfileRepository.findByUserIdForUpdate(1L)).thenReturn(Optional.of(profile));
        when(timeSlotRepository.existsOverlappingSlot(10L, start, end)).thenReturn(true);

        assertThatThrownBy(() -> timeSlotService.createSlot(1L, new CreateTimeSlotRequest(start, end)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("overlaps");

        verify(timeSlotRepository, never()).save(any());
    }

    @Test
    void deleteSlotRejectsNonOwner() {
        TutorProfile rahulProfile = createTutorProfile(1L, 10L, "Rahul");
        TimeSlot slot = new TimeSlot(rahulProfile, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        ReflectionTestUtils.setField(slot, "id", 99L);

        when(timeSlotRepository.findByIdForUpdate(99L)).thenReturn(Optional.of(slot));

        assertThatThrownBy(() -> timeSlotService.deleteMySlot(2L, 99L))
                .isInstanceOf(ForbiddenOperationException.class);

        verify(timeSlotRepository, never()).delete(any());
    }

    @Test
    void deleteSlotWithPendingRequestsArchivesSlotDeclinesPendingAndNotifiesLearners() {
        TutorProfile rahulProfile = createTutorProfile(1L, 10L, "Rahul");
        TimeSlot slot = new TimeSlot(rahulProfile, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        ReflectionTestUtils.setField(slot, "id", 99L);

        User learner = new User("Student A", "studenta@example.com", "hashed", Role.LEARNER);
        ReflectionTestUtils.setField(learner, "id", 2L);
        SessionRequest pending = new SessionRequest(learner, slot, "Java Streams", "Practice");

        when(timeSlotRepository.findByIdForUpdate(99L)).thenReturn(Optional.of(slot));
        when(sessionRequestRepository.existsByTimeSlotIdAndStatus(99L, SessionStatus.CONFIRMED)).thenReturn(false);
        when(sessionRequestRepository.existsByTimeSlotId(99L)).thenReturn(true);
        when(sessionRequestRepository.findByTimeSlotIdAndStatus(99L, SessionStatus.PENDING))
                .thenReturn(List.of(pending));

        timeSlotService.deleteMySlot(1L, 99L);

        assertThat(slot.isArchived()).isTrue();
        assertThat(slot.isAvailable()).isFalse();
        assertThat(pending.getStatus()).isEqualTo(SessionStatus.DECLINED);
        verify(notificationService).notifyUser(eq(learner), contains("time slot was removed"));
        verify(timeSlotRepository, never()).delete(any());
    }

    private TutorProfile createTutorProfile(Long userId, Long profileId, String name) {
        User user = new User(name, name.toLowerCase() + "@example.com", "hashed", Role.TUTOR);
        ReflectionTestUtils.setField(user, "id", userId);
        TutorProfile profile = new TutorProfile(user, "Tutor bio");
        ReflectionTestUtils.setField(profile, "id", profileId);
        return profile;
    }
}
