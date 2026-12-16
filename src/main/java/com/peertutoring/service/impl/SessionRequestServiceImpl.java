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

import java.time.Clock;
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
    private final Clock clock;

    public SessionRequestServiceImpl(
            SessionRequestRepository sessionRequestRepository,
            TimeSlotRepository timeSlotRepository,
            UserRepository userRepository,
            NotificationService notificationService,
            Clock clock
    ) {
        this.sessionRequestRepository = sessionRequestRepository;
        this.timeSlotRepository = timeSlotRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public SessionRequestResponse createRequest(Long learnerId, Long slotId, CreateSessionRequest request) {
        User learner = userRepository.findById(learnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Learner account not found."));

        if (learner.getRole() != Role.LEARNER) {
            throw new ForbiddenOperationException("Only users with the LEARNER role can request tutoring sessions.");
        }

        TimeSlot slot = timeSlotRepository.findWithTutorById(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found with id: " + slotId));

        if (slot.isArchived()) {
            throw new ConflictException("This time slot is no longer available.");
        }

        Instant now = Instant.now(clock);
        if (!slot.getStartTime().isAfter(now)) {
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
        // Fetch scalar IDs first without loading entities into the L1 cache before locks are acquired
        SessionRequestRepository.LockTargets targets = sessionRequestRepository.findLockTargetsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        // Acquire pessimistic locks in strict global order (User -> TimeSlot -> SessionRequest) to avoid deadlocks
        User learner = userRepository.findByIdForUpdate(targets.getLearnerId())
                .orElseThrow(() -> new ResourceNotFoundException("Learner account not found."));
        TimeSlot slot = timeSlotRepository.findByIdForUpdate(targets.getTimeSlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found."));
        SessionRequest sessionRequest = sessionRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        User tutorUser = slot.getTutorProfile().getUser();
        if (!tutorUser.getId().equals(tutorUserId)) {
            throw new ForbiddenOperationException("You do not have permission to decide on another tutor's request.");
        }

        if (!sessionRequest.getStatus().canTransitionTo(SessionStatus.CONFIRMED)) {
            throw new ConflictException(
                    "Only PENDING requests can be accepted. Current status: " + sessionRequest.getStatus()
            );
        }

        if (slot.isArchived()) {
            throw new ConflictException("Cannot accept a request for an archived time slot.");
        }

        Instant now = Instant.now(clock);
        if (!slot.getStartTime().isAfter(now)) {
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
        SessionRequestRepository.LockTargets targets = sessionRequestRepository.findLockTargetsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        TimeSlot slot = timeSlotRepository.findByIdForUpdate(targets.getTimeSlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found."));
        SessionRequest sessionRequest = sessionRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        User tutorUser = slot.getTutorProfile().getUser();
        if (!tutorUser.getId().equals(tutorUserId)) {
            throw new ForbiddenOperationException("You do not have permission to decide on another tutor's request.");
        }

        if (!sessionRequest.getStatus().canTransitionTo(SessionStatus.DECLINED)) {
            throw new ConflictException(
                    "Only PENDING requests can be declined. Current status: " + sessionRequest.getStatus()
            );
        }

        sessionRequest.setStatus(SessionStatus.DECLINED);
        SessionRequest updated = sessionRequestRepository.save(sessionRequest);

        notificationService.notifyUser(
                sessionRequest.getLearner(),
                "Your tutoring request for '" + sessionRequest.getTopic()
                        + "' with " + tutorUser.getName() + " has been declined."
        );

        return SessionRequestResponse.from(updated);
    }

    @Override
    @Transactional
    public SessionRequestResponse cancelSession(Long currentUserId, Long requestId) {
        SessionRequestRepository.LockTargets targets = sessionRequestRepository.findLockTargetsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        TimeSlot slot = timeSlotRepository.findByIdForUpdate(targets.getTimeSlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found."));
        SessionRequest sessionRequest = sessionRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        boolean isLearner = sessionRequest.getLearner().getId().equals(currentUserId);
        boolean isTutor = slot.getTutorProfile().getUser().getId().equals(currentUserId);
        if (!isLearner && !isTutor) {
            throw new ForbiddenOperationException("Only session participants can cancel a confirmed session.");
        }

        if (!sessionRequest.getStatus().canTransitionTo(SessionStatus.CANCELLED)) {
            throw new ConflictException(
                    "Only CONFIRMED sessions can be cancelled. Current status: " + sessionRequest.getStatus()
            );
        }

        Instant now = Instant.now(clock);
        if (!slot.getStartTime().isAfter(now)) {
            throw new ConflictException("Cannot cancel a session after its scheduled start time.");
        }

        sessionRequest.setStatus(SessionStatus.CANCELLED);
        if (!slot.isArchived()) {
            slot.setAvailable(true);
            timeSlotRepository.save(slot);
        }
        SessionRequest updated = sessionRequestRepository.save(sessionRequest);
        return SessionRequestResponse.from(updated);
    }

    @Override
    @Transactional
    public SessionRequestResponse completeSession(Long tutorUserId, Long requestId) {
        SessionRequestRepository.LockTargets targets = sessionRequestRepository.findLockTargetsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        TimeSlot slot = timeSlotRepository.findByIdForUpdate(targets.getTimeSlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found."));
        SessionRequest sessionRequest = sessionRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Session request not found with id: " + requestId));

        if (!slot.getTutorProfile().getUser().getId().equals(tutorUserId)) {
            throw new ForbiddenOperationException("Only the owning tutor can mark this session as completed.");
        }

        if (!sessionRequest.getStatus().canTransitionTo(SessionStatus.COMPLETED)) {
            throw new ConflictException(
                    "Only CONFIRMED sessions can be marked completed. Current status: " + sessionRequest.getStatus()
            );
        }

        Instant now = Instant.now(clock);
        if (slot.getStartTime().isAfter(now)) {
            throw new ConflictException("Cannot mark a session as completed before its scheduled start time.");
        }

        sessionRequest.setStatus(SessionStatus.COMPLETED);
        SessionRequest updated = sessionRequestRepository.save(sessionRequest);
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
        return requests.stream().map(SessionRequestResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionRequestResponse> getTutorRequests(Long tutorUserId, SessionStatus status) {
        List<SessionRequest> requests = status == null
                ? sessionRequestRepository.findByTimeSlotTutorProfileUserIdOrderByCreatedAtDesc(tutorUserId)
                : sessionRequestRepository.findByTimeSlotTutorProfileUserIdAndStatusOrderByCreatedAtDesc(
                        tutorUserId, status
                );
        return requests.stream().map(SessionRequestResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionRequestResponse> getLearnerSessionHistory(Long learnerId, SessionStatus status) {
        List<SessionRequest> sessions = status == null
                ? sessionRequestRepository.findByLearnerIdOrderByCreatedAtDesc(learnerId).stream()
                        .filter(sr -> sr.getStatus() != SessionStatus.PENDING)
                        .toList()
                : sessionRequestRepository.findByLearnerIdAndStatusOrderByCreatedAtDesc(learnerId, status);
        return sessions.stream().map(SessionRequestResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionRequestResponse> getTutorSessionHistory(Long tutorUserId, SessionStatus status) {
        List<SessionRequest> sessions = status == null
                ? sessionRequestRepository.findByTimeSlotTutorProfileUserIdOrderByCreatedAtDesc(tutorUserId).stream()
                        .filter(sr -> sr.getStatus() != SessionStatus.PENDING)
                        .toList()
                : sessionRequestRepository.findByTimeSlotTutorProfileUserIdAndStatusOrderByCreatedAtDesc(
                        tutorUserId, status
                );
        return sessions.stream().map(SessionRequestResponse::from).toList();
    }
}
