package com.peertutoring.service.impl;

import com.peertutoring.dto.request.CreateSessionRequest;
import com.peertutoring.dto.response.SessionRequestResponse;
import com.peertutoring.entity.SessionRequest;
import com.peertutoring.entity.TimeSlot;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.enums.SessionStatus;
import com.peertutoring.exception.BadRequestException;
import com.peertutoring.exception.ConflictException;
import com.peertutoring.exception.ForbiddenOperationException;
import com.peertutoring.exception.ResourceNotFoundException;
import com.peertutoring.repository.SessionRequestRepository;
import com.peertutoring.repository.TimeSlotRepository;
import com.peertutoring.repository.UserRepository;
import com.peertutoring.service.NotificationService;
import com.peertutoring.service.SessionRequestService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Implements session booking rules, explicit status transitions,
 * pessimistic locking for concurrent booking safety, and notifications.
 */
@Service
public class SessionRequestServiceImpl implements SessionRequestService {

    private static final List<SessionStatus> ACTIVE_REQUEST_STATUSES =
            List.of(SessionStatus.PENDING, SessionStatus.CONFIRMED);

    private final SessionRequestRepository sessionRequestRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    public SessionRequestServiceImpl(
            SessionRequestRepository sessionRequestRepository,
            TimeSlotRepository timeSlotRepository,
            UserRepository userRepository,
            NotificationService notificationService
    ) {
        this.sessionRequestRepository = sessionRequestRepository;
        this.timeSlotRepository = timeSlotRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    @Override
    @Transactional
    public SessionRequestResponse createRequest(Long learnerId, Long slotId, CreateSessionRequest request) {
        // Lock in strict global order (learner User -> TimeSlot) to prevent duplicate concurrent requests
        User learner = userRepository.findByIdForUpdate(learnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Learner account not found."));

        if (learner.getRole() != Role.LEARNER) {
            throw new ForbiddenOperationException("Only users with the LEARNER role can request tutoring sessions.");
        }

        TimeSlot slot = timeSlotRepository.findByIdForUpdate(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found with id: " + slotId));

        if (slot.isArchived()) {
            throw new ConflictException("This time slot is no longer available.");
        }

        if (!slot.getStartTime().isAfter(Instant.now())) {
            throw new BadRequestException("Cannot request a past or already started time slot.");
        }

        if (!slot.isAvailable() || sessionRequestRepository.existsByTimeSlotIdAndStatus(slotId, SessionStatus.CONFIRMED)) {
            throw new ConflictException("This time slot has already been booked.");
        }

        boolean duplicateActive = sessionRequestRepository.existsByLearnerIdAndTimeSlotIdAndStatusIn(
                learnerId,
                slotId,
                ACTIVE_REQUEST_STATUSES
        );
        if (duplicateActive) {
            throw new ConflictException("You already have an active request for this time slot.");
        }

        String trimmedGoal = request.learningGoal() != null ? request.learningGoal().trim() : null;
        SessionRequest saved = sessionRequestRepository.save(
                new SessionRequest(learner, slot, request.topic().trim(), trimmedGoal)
        );
        return SessionRequestResponse.from(saved);
    }

    @Override
    @Transactional
    public SessionRequestResponse acceptRequest(Long tutorUserId, Long requestId) {
        // Read scalar IDs first without loading entities into the persistence context before locking
        SessionRequestRepository.LockTargets targets = findLockTargetsOrThrow(requestId);

        // Acquire PostgreSQL row locks in a consistent order (User -> TimeSlot -> SessionRequest)
        User learner = userRepository.findByIdForUpdate(targets.getLearnerId())
                .orElseThrow(() -> new ResourceNotFoundException("Learner account not found."));
        TimeSlot slot = timeSlotRepository.findByIdForUpdate(targets.getTimeSlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found."));
        SessionRequest sessionRequest = sessionRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        User tutorUser = verifyTutorOwnership(slot, tutorUserId,
                "You do not have permission to decide on another tutor's request.");
        requireValidTransition(sessionRequest, SessionStatus.CONFIRMED, "Only PENDING requests can be accepted.");

        if (slot.isArchived()) {
            throw new ConflictException("Cannot accept a request for an archived time slot.");
        }

        if (!slot.getStartTime().isAfter(Instant.now())) {
            throw new ConflictException("Cannot accept a request for a time slot that has already started.");
        }

        if (!slot.isAvailable() || sessionRequestRepository.existsByTimeSlotIdAndStatus(slot.getId(), SessionStatus.CONFIRMED)) {
            throw new ConflictException("This time slot has already been booked.");
        }

        boolean learnerHasConflict = sessionRequestRepository.existsOverlappingConfirmedForLearner(
                learner.getId(),
                slot.getStartTime(),
                slot.getEndTime()
        );
        if (learnerHasConflict) {
            throw new ConflictException("The learner already has an overlapping confirmed session.");
        }

        sessionRequest.setStatus(SessionStatus.CONFIRMED);
        slot.setAvailable(false);
        timeSlotRepository.save(slot);
        SessionRequest updated = sessionRequestRepository.save(sessionRequest);

        notificationService.notifyUser(
                learner,
                "Your tutoring request for '" + sessionRequest.getTopic()
                        + "' with " + tutorUser.getName() + " has been accepted."
        );

        return SessionRequestResponse.from(updated);
    }

    @Override
    @Transactional
    public SessionRequestResponse declineRequest(Long tutorUserId, Long requestId) {
        LockedSession locked = lockSlotAndRequest(requestId);
        User tutorUser = verifyTutorOwnership(locked.slot(), tutorUserId,
                "You do not have permission to decide on another tutor's request.");
        requireValidTransition(locked.request(), SessionStatus.DECLINED, "Only PENDING requests can be declined.");

        locked.request().setStatus(SessionStatus.DECLINED);
        SessionRequest updated = sessionRequestRepository.save(locked.request());

        notificationService.notifyUser(
                locked.request().getLearner(),
                "Your tutoring request for '" + locked.request().getTopic()
                        + "' with " + tutorUser.getName() + " has been declined."
        );

        return SessionRequestResponse.from(updated);
    }

    @Override
    @Transactional
    public SessionRequestResponse cancelSession(Long currentUserId, Long requestId) {
        LockedSession locked = lockSlotAndRequest(requestId);
        TimeSlot slot = locked.slot();
        SessionRequest sessionRequest = locked.request();

        User learner = sessionRequest.getLearner();
        User tutorUser = slot.getTutorProfile().getUser();
        boolean isLearner = learner.getId().equals(currentUserId);
        boolean isTutor = tutorUser.getId().equals(currentUserId);
        if (!isLearner && !isTutor) {
            throw new ForbiddenOperationException("Only session participants can cancel a session or request.");
        }

        requireValidTransition(sessionRequest, SessionStatus.CANCELLED,
                "Only PENDING or CONFIRMED sessions can be cancelled.");

        SessionStatus previousStatus = sessionRequest.getStatus();
        if (previousStatus == SessionStatus.PENDING) {
            if (!isLearner) {
                throw new ForbiddenOperationException(
                        "Only the requesting learner can cancel a pending request."
                );
            }
            sessionRequest.setStatus(SessionStatus.CANCELLED);
            return SessionRequestResponse.from(sessionRequestRepository.save(sessionRequest));
        }

        if (!slot.getStartTime().isAfter(Instant.now())) {
            throw new ConflictException("Cannot cancel a confirmed session after its scheduled start time.");
        }

        sessionRequest.setStatus(SessionStatus.CANCELLED);
        if (!slot.isArchived()) {
            slot.setAvailable(true);
            timeSlotRepository.save(slot);
        }
        SessionRequest updated = sessionRequestRepository.save(sessionRequest);

        User otherParticipant = isLearner ? tutorUser : learner;
        String cancelledBy = isLearner ? learner.getName() : tutorUser.getName();
        notificationService.notifyUser(
                otherParticipant,
                "Your confirmed session for '" + sessionRequest.getTopic() + "' has been cancelled by " + cancelledBy + "."
        );

        return SessionRequestResponse.from(updated);
    }

    @Override
    @Transactional
    public SessionRequestResponse completeSession(Long tutorUserId, Long requestId) {
        LockedSession locked = lockSlotAndRequest(requestId);
        verifyTutorOwnership(locked.slot(), tutorUserId,
                "Only the owning tutor can mark this session as completed.");
        requireValidTransition(locked.request(), SessionStatus.COMPLETED,
                "Only CONFIRMED sessions can be marked completed.");

        if (locked.slot().getEndTime().isAfter(Instant.now())) {
            throw new ConflictException("Cannot mark a session as completed before the session has ended.");
        }

        locked.request().setStatus(SessionStatus.COMPLETED);
        SessionRequest updated = sessionRequestRepository.save(locked.request());
        return SessionRequestResponse.from(updated);
    }

    @Override
    @Transactional(readOnly = true)
    public SessionRequestResponse getRequestById(Long currentUserId, Long requestId) {
        SessionRequest sessionRequest = sessionRequestRepository.findWithDetailsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        boolean isLearner = sessionRequest.getLearner().getId().equals(currentUserId);
        boolean isTutor = sessionRequest.getTimeSlot().getTutorProfile().getUser().getId().equals(currentUserId);
        if (!isLearner && !isTutor) {
            throw new ForbiddenOperationException("You do not have permission to view this session request.");
        }

        return SessionRequestResponse.from(sessionRequest);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionRequestResponse> getLearnerRequests(Long learnerId, SessionStatus status) {
        List<SessionRequest> requests = status == null
                ? sessionRequestRepository.findByLearnerIdOrderByCreatedAtDesc(learnerId)
                : sessionRequestRepository.findByLearnerIdAndStatusOrderByCreatedAtDesc(learnerId, status);
        return toResponses(requests, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionRequestResponse> getTutorRequests(Long tutorUserId, SessionStatus status) {
        List<SessionRequest> requests = status == null
                ? sessionRequestRepository.findByTimeSlotTutorProfileUserIdOrderByCreatedAtDesc(tutorUserId)
                : sessionRequestRepository.findByTimeSlotTutorProfileUserIdAndStatusOrderByCreatedAtDesc(
                        tutorUserId, status
                );
        return toResponses(requests, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionRequestResponse> getLearnerSessionHistory(Long learnerId, SessionStatus status) {
        List<SessionRequest> requests = status == null
                ? sessionRequestRepository.findByLearnerIdOrderByCreatedAtDesc(learnerId)
                : sessionRequestRepository.findByLearnerIdAndStatusOrderByCreatedAtDesc(learnerId, status);
        return toResponses(requests, status == null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionRequestResponse> getTutorSessionHistory(Long tutorUserId, SessionStatus status) {
        List<SessionRequest> requests = status == null
                ? sessionRequestRepository.findByTimeSlotTutorProfileUserIdOrderByCreatedAtDesc(tutorUserId)
                : sessionRequestRepository.findByTimeSlotTutorProfileUserIdAndStatusOrderByCreatedAtDesc(
                        tutorUserId, status
                );
        return toResponses(requests, status == null);
    }

    private SessionRequestRepository.LockTargets findLockTargetsOrThrow(Long requestId) {
        return sessionRequestRepository.findLockTargetsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));
    }

    private LockedSession lockSlotAndRequest(Long requestId) {
        SessionRequestRepository.LockTargets targets = findLockTargetsOrThrow(requestId);
        TimeSlot slot = timeSlotRepository.findByIdForUpdate(targets.getTimeSlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found."));
        SessionRequest sessionRequest = sessionRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));
        return new LockedSession(slot, sessionRequest);
    }

    private User verifyTutorOwnership(TimeSlot slot, Long tutorUserId, String message) {
        User tutorUser = slot.getTutorProfile().getUser();
        if (!tutorUser.getId().equals(tutorUserId)) {
            throw new ForbiddenOperationException(message);
        }
        return tutorUser;
    }

    private void requireValidTransition(SessionRequest request, SessionStatus targetStatus, String prefix) {
        if (!request.getStatus().canTransitionTo(targetStatus)) {
            throw new ConflictException(prefix + " Current status: " + request.getStatus());
        }
    }

    private List<SessionRequestResponse> toResponses(List<SessionRequest> requests, boolean excludePending) {
        return requests.stream()
                .filter(sr -> !excludePending || sr.getStatus() != SessionStatus.PENDING)
                .map(SessionRequestResponse::from)
                .toList();
    }

    private record LockedSession(TimeSlot slot, SessionRequest request) {
    }
}
