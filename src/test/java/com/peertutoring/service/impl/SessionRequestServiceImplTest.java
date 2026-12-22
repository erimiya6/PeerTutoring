package com.peertutoring.service.impl;

import com.peertutoring.dto.request.CreateSessionRequest;
import com.peertutoring.dto.response.SessionRequestResponse;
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
import com.peertutoring.repository.UserRepository;
import com.peertutoring.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionRequestServiceImplTest {

    @Mock
    private SessionRequestRepository sessionRequestRepository;

    @Mock
    private TimeSlotRepository timeSlotRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    private SessionRequestServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SessionRequestServiceImpl(
                sessionRequestRepository,
                timeSlotRepository,
                userRepository,
                notificationService
        );
    }

    @Test
    void createRequestSavesPendingRequestForFutureOpenSlot() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        TimeSlot slot = createSlot(10L, 1L, "Rahul", Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));

        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(learner));
        when(timeSlotRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(slot));
        when(sessionRequestRepository.existsByTimeSlotIdAndStatus(10L, SessionStatus.CONFIRMED)).thenReturn(false);
        when(sessionRequestRepository.existsByLearnerIdAndTimeSlotIdAndStatusIn(
                2L, 10L, List.of(SessionStatus.PENDING, SessionStatus.CONFIRMED)))
                .thenReturn(false);
        when(sessionRequestRepository.save(any(SessionRequest.class))).thenAnswer(inv -> {
            SessionRequest sr = inv.getArgument(0);
            ReflectionTestUtils.setField(sr, "id", 100L);
            return sr;
        });

        SessionRequestResponse response = service.createRequest(2L, 10L, new CreateSessionRequest("Java Streams", "Practice"));

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.status()).isEqualTo(SessionStatus.PENDING);
        assertThat(slot.isAvailable()).isTrue();
    }

    @Test
    void createRequestRejectsPastSlotAndDuplicateActiveRequest() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        TimeSlot pastSlot = createSlot(10L, 1L, "Rahul", Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));

        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(learner));
        when(timeSlotRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(pastSlot));

        assertThatThrownBy(() -> service.createRequest(2L, 10L, new CreateSessionRequest("Java", null)))
                .isInstanceOf(BadRequestException.class);

        TimeSlot futureSlot = createSlot(11L, 1L, "Rahul", Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));
        when(timeSlotRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(futureSlot));
        when(sessionRequestRepository.existsByTimeSlotIdAndStatus(11L, SessionStatus.CONFIRMED)).thenReturn(false);
        when(sessionRequestRepository.existsByLearnerIdAndTimeSlotIdAndStatusIn(
                2L, 11L, List.of(SessionStatus.PENDING, SessionStatus.CONFIRMED)))
                .thenReturn(true);

        assertThatThrownBy(() -> service.createRequest(2L, 11L, new CreateSessionRequest("Java", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void acceptRequestConfirmsSlotAndNotifiesLearner() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        TimeSlot slot = createSlot(10L, 1L, "Rahul", Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));
        SessionRequest req = createSessionRequest(100L, learner, slot, SessionStatus.PENDING);

        stubLockTargets(100L, 2L, 10L);
        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(learner));
        when(timeSlotRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(slot));
        when(sessionRequestRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(req));
        when(sessionRequestRepository.existsByTimeSlotIdAndStatus(10L, SessionStatus.CONFIRMED)).thenReturn(false);
        when(sessionRequestRepository.existsOverlappingConfirmedForLearner(2L, slot.getStartTime(), slot.getEndTime()))
                .thenReturn(false);
        when(sessionRequestRepository.save(req)).thenReturn(req);

        SessionRequestResponse response = service.acceptRequest(1L, 100L);

        assertThat(response.status()).isEqualTo(SessionStatus.CONFIRMED);
        assertThat(slot.isAvailable()).isFalse();
        verify(notificationService).notifyUser(eq(learner), contains("accepted"));
    }

    @Test
    void acceptRequestRejectsNonOwnerAndOverlappingLearnerSession() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        TimeSlot slot = createSlot(10L, 1L, "Rahul", Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));
        SessionRequest req = createSessionRequest(100L, learner, slot, SessionStatus.PENDING);

        stubLockTargets(100L, 2L, 10L);
        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(learner));
        when(timeSlotRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(slot));
        when(sessionRequestRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(req));

        assertThatThrownBy(() -> service.acceptRequest(99L, 100L))
                .isInstanceOf(ForbiddenOperationException.class);

        when(sessionRequestRepository.existsByTimeSlotIdAndStatus(10L, SessionStatus.CONFIRMED)).thenReturn(false);
        when(sessionRequestRepository.existsOverlappingConfirmedForLearner(2L, slot.getStartTime(), slot.getEndTime()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.acceptRequest(1L, 100L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("overlapping confirmed session");
    }

    @Test
    void declineRequestLeavesSlotAvailableAndNotifiesLearner() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        TimeSlot slot = createSlot(10L, 1L, "Rahul", Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));
        SessionRequest req = createSessionRequest(100L, learner, slot, SessionStatus.PENDING);

        stubLockTargets(100L, 2L, 10L);
        when(timeSlotRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(slot));
        when(sessionRequestRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(req));
        when(sessionRequestRepository.save(req)).thenReturn(req);

        SessionRequestResponse response = service.declineRequest(1L, 100L);

        assertThat(response.status()).isEqualTo(SessionStatus.DECLINED);
        assertThat(slot.isAvailable()).isTrue();
        verify(notificationService).notifyUser(eq(learner), contains("declined"));
    }

    @Test
    void learnerCanCancelPendingRequestWhileTutorMustUseDecline() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        TimeSlot futureSlot = createSlot(10L, 1L, "Rahul", Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));
        SessionRequest pendingReq = createSessionRequest(100L, learner, futureSlot, SessionStatus.PENDING);

        stubLockTargets(100L, 2L, 10L);
        when(timeSlotRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(futureSlot));
        when(sessionRequestRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(pendingReq));
        when(sessionRequestRepository.save(pendingReq)).thenReturn(pendingReq);

        assertThatThrownBy(() -> service.cancelSession(1L, 100L))
                .isInstanceOf(ForbiddenOperationException.class);

        SessionRequestResponse cancelled = service.cancelSession(2L, 100L);
        assertThat(cancelled.status()).isEqualTo(SessionStatus.CANCELLED);
        assertThat(futureSlot.isAvailable()).isTrue();
    }

    @Test
    void cancelAndCompleteEnforceTimingAndStateTransitions() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        TimeSlot futureSlot = createSlot(10L, 1L, "Rahul", Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));
        futureSlot.setAvailable(false);
        SessionRequest confirmedFuture = createSessionRequest(100L, learner, futureSlot, SessionStatus.CONFIRMED);

        stubLockTargets(100L, 2L, 10L);
        when(timeSlotRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(futureSlot));
        when(sessionRequestRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(confirmedFuture));
        when(sessionRequestRepository.save(confirmedFuture)).thenReturn(confirmedFuture);

        // Cannot complete before session ends
        assertThatThrownBy(() -> service.completeSession(1L, 100L))
                .isInstanceOf(ConflictException.class);

        // Can cancel before start time and slot becomes available again
        SessionRequestResponse cancelled = service.cancelSession(2L, 100L);
        assertThat(cancelled.status()).isEqualTo(SessionStatus.CANCELLED);
        assertThat(futureSlot.isAvailable()).isTrue();

        // Cannot complete a cancelled session
        assertThatThrownBy(() -> service.completeSession(1L, 100L))
                .isInstanceOf(ConflictException.class);

        // Ongoing session (started 30m ago, ends 30m from now) cannot be cancelled or completed yet
        TimeSlot ongoingSlot = createSlot(11L, 1L, "Rahul", Instant.now().minusSeconds(1800), Instant.now().plusSeconds(1800));
        SessionRequest confirmedOngoing = createSessionRequest(101L, learner, ongoingSlot, SessionStatus.CONFIRMED);
        stubLockTargets(101L, 2L, 11L);
        when(timeSlotRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(ongoingSlot));
        when(sessionRequestRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(confirmedOngoing));

        assertThatThrownBy(() -> service.cancelSession(2L, 101L))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.completeSession(1L, 101L))
                .isInstanceOf(ConflictException.class);

        // Ended session can be marked completed by tutor
        TimeSlot endedSlot = createSlot(12L, 1L, "Rahul", Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600));
        SessionRequest confirmedEnded = createSessionRequest(102L, learner, endedSlot, SessionStatus.CONFIRMED);
        stubLockTargets(102L, 2L, 12L);
        when(timeSlotRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(endedSlot));
        when(sessionRequestRepository.findByIdForUpdate(102L)).thenReturn(Optional.of(confirmedEnded));
        when(sessionRequestRepository.save(confirmedEnded)).thenReturn(confirmedEnded);

        SessionRequestResponse completed = service.completeSession(1L, 102L);
        assertThat(completed.status()).isEqualTo(SessionStatus.COMPLETED);
    }

    private void stubLockTargets(Long requestId, Long learnerId, Long slotId) {
        SessionRequestRepository.LockTargets targets = new SessionRequestRepository.LockTargets() {
            @Override
            public Long getLearnerId() {
                return learnerId;
            }

            @Override
            public Long getTimeSlotId() {
                return slotId;
            }
        };
        when(sessionRequestRepository.findLockTargetsById(requestId)).thenReturn(Optional.of(targets));
    }

    private User createUser(Long id, String name, Role role) {
        User user = new User(name, name.replace(" ", "").toLowerCase() + "@example.com", "hashed", role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private TimeSlot createSlot(Long slotId, Long tutorUserId, String tutorName, Instant start, Instant end) {
        User tutor = createUser(tutorUserId, tutorName, Role.TUTOR);
        TutorProfile profile = new TutorProfile(tutor, "Tutor bio");
        ReflectionTestUtils.setField(profile, "id", tutorUserId * 10);
        TimeSlot slot = new TimeSlot(profile, start, end);
        ReflectionTestUtils.setField(slot, "id", slotId);
        return slot;
    }

    private SessionRequest createSessionRequest(Long id, User learner, TimeSlot slot, SessionStatus status) {
        SessionRequest req = new SessionRequest(learner, slot, "Java Generics", "Master wildcards");
        req.setStatus(status);
        ReflectionTestUtils.setField(req, "id", id);
        return req;
    }
}
