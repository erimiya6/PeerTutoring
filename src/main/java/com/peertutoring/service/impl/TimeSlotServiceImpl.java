package com.peertutoring.service.impl;

import com.peertutoring.dto.request.CreateTimeSlotRequest;
import com.peertutoring.dto.response.PagedResponse;
import com.peertutoring.dto.response.TimeSlotResponse;
import com.peertutoring.entity.SessionRequest;
import com.peertutoring.entity.TimeSlot;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.enums.Role;
import com.peertutoring.enums.SessionStatus;
import com.peertutoring.exception.BadRequestException;
import com.peertutoring.exception.ConflictException;
import com.peertutoring.exception.ForbiddenOperationException;
import com.peertutoring.exception.ResourceNotFoundException;
import com.peertutoring.repository.SessionRequestRepository;
import com.peertutoring.repository.TimeSlotRepository;
import com.peertutoring.repository.TutorProfileRepository;
import com.peertutoring.service.NotificationService;
import com.peertutoring.service.TimeSlotService;
import com.peertutoring.util.SortUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Implements time slot validation, interval overlap rejection, ownership checks, and discovery.
 */
@Service
public class TimeSlotServiceImpl implements TimeSlotService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "startTime", "endTime", "createdAt");

    private final TimeSlotRepository timeSlotRepository;
    private final TutorProfileRepository tutorProfileRepository;
    private final SessionRequestRepository sessionRequestRepository;
    private final NotificationService notificationService;

    public TimeSlotServiceImpl(
            TimeSlotRepository timeSlotRepository,
            TutorProfileRepository tutorProfileRepository,
            SessionRequestRepository sessionRequestRepository,
            NotificationService notificationService
    ) {
        this.timeSlotRepository = timeSlotRepository;
        this.tutorProfileRepository = tutorProfileRepository;
        this.sessionRequestRepository = sessionRequestRepository;
        this.notificationService = notificationService;
    }

    @Override
    @Transactional
    public TimeSlotResponse createSlot(Long currentUserId, CreateTimeSlotRequest request) {
        validateSlotTimes(request);

        // Lock the tutor's profile row to serialize concurrent slot creation by the same tutor
        TutorProfile profile = tutorProfileRepository.findByUserIdForUpdate(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Tutor profile not found. Please create your tutor profile before publishing time slots."
                ));

        if (profile.getUser().getRole() != Role.TUTOR) {
            throw new ForbiddenOperationException("Only users with the TUTOR role can publish time slots.");
        }

        boolean overlaps = timeSlotRepository.existsOverlappingSlot(
                profile.getId(),
                request.startTime(),
                request.endTime()
        );
        if (overlaps) {
            throw new ConflictException("This time slot overlaps with an existing time slot.");
        }

        TimeSlot saved = timeSlotRepository.save(new TimeSlot(profile, request.startTime(), request.endTime()));
        return TimeSlotResponse.from(saved);
    }

    @Override
    @Transactional
    public TimeSlotResponse updateSlot(Long currentUserId, Long slotId, CreateTimeSlotRequest request) {
        validateSlotTimes(request);

        TutorProfile profile = tutorProfileRepository.findByUserIdForUpdate(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor profile not found."));

        if (profile.getUser().getRole() != Role.TUTOR) {
            throw new ForbiddenOperationException("Only users with the TUTOR role can edit time slots.");
        }

        TimeSlot slot = timeSlotRepository.findByIdForUpdate(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found with id: " + slotId));

        if (!slot.getTutorProfile().getId().equals(profile.getId())) {
            throw new ForbiddenOperationException("You do not have permission to edit another tutor's time slot.");
        }

        if (slot.isArchived()) {
            throw new ConflictException("Archived time slots cannot be edited.");
        }

        boolean hasActiveRequests = sessionRequestRepository.existsByTimeSlotIdAndStatusIn(
                slotId,
                List.of(SessionStatus.PENDING, SessionStatus.CONFIRMED)
        );
        if (hasActiveRequests) {
            throw new ConflictException(
                    "Cannot edit a time slot that has pending or confirmed session requests."
            );
        }

        boolean overlaps = timeSlotRepository.existsOverlappingSlotExcludingSelf(
                profile.getId(),
                slotId,
                request.startTime(),
                request.endTime()
        );
        if (overlaps) {
            throw new ConflictException("This time slot overlaps with an existing time slot.");
        }

        slot.setStartTime(request.startTime());
        slot.setEndTime(request.endTime());
        TimeSlot updated = timeSlotRepository.save(slot);
        return TimeSlotResponse.from(updated);
    }

    private void validateSlotTimes(CreateTimeSlotRequest request) {
        Instant now = Instant.now();
        if (!request.startTime().isAfter(now)) {
            throw new BadRequestException("Time slot start time must be in the future.");
        }
        if (!request.endTime().isAfter(request.startTime())) {
            throw new BadRequestException("Time slot end time must be after start time.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<TimeSlotResponse> getMySlots(Long currentUserId) {
        TutorProfile profile = tutorProfileRepository.findWithDetailsByUserId(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor profile not found."));

        return timeSlotRepository.findByTutorProfileIdAndArchivedFalseOrderByStartTimeAsc(profile.getId())
                .stream()
                .map(TimeSlotResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TimeSlotResponse> getTutorAvailableSlots(Long tutorProfileId) {
        if (!tutorProfileRepository.existsById(tutorProfileId)) {
            throw new ResourceNotFoundException("Tutor profile not found with id: " + tutorProfileId);
        }

        Instant now = Instant.now();
        return timeSlotRepository
                .findByTutorProfileIdAndArchivedFalseAndAvailableTrueAndStartTimeAfterOrderByStartTimeAsc(
                        tutorProfileId,
                        now
                )
                .stream()
                .map(TimeSlotResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<TimeSlotResponse> browseAvailableSlots(String subjectName, Pageable pageable) {
        SortUtils.validateSortFields(pageable, ALLOWED_SORT_FIELDS);
        Instant now = Instant.now();
        Page<TimeSlot> page;
        if (subjectName != null && !subjectName.isBlank()) {
            page = timeSlotRepository.findAvailableFutureSlotsBySubject(now, subjectName.trim(), pageable);
        } else {
            page = timeSlotRepository.findAvailableFutureSlots(now, pageable);
        }
        return PagedResponse.from(page.map(TimeSlotResponse::from));
    }

    @Override
    @Transactional
    public void deleteMySlot(Long currentUserId, Long slotId) {
        TimeSlot slot = timeSlotRepository.findByIdForUpdate(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Time slot not found with id: " + slotId));

        if (!slot.getTutorProfile().getUser().getId().equals(currentUserId)) {
            throw new ForbiddenOperationException("You do not have permission to delete another tutor's time slot.");
        }

        if (sessionRequestRepository.existsByTimeSlotIdAndStatus(slotId, SessionStatus.CONFIRMED)) {
            throw new ConflictException(
                    "Cannot remove a time slot that has a confirmed session. Cancel the session first."
            );
        }

        if (sessionRequestRepository.existsByTimeSlotId(slotId)) {
            // Auto-decline any lingering PENDING requests and notify affected learners before archiving
            List<SessionRequest> pendingRequests =
                    sessionRequestRepository.findByTimeSlotIdAndStatus(slotId, SessionStatus.PENDING);
            String tutorName = slot.getTutorProfile().getUser().getName();
            for (SessionRequest pending : pendingRequests) {
                pending.setStatus(SessionStatus.DECLINED);
                sessionRequestRepository.save(pending);
                notificationService.notifyUser(
                        pending.getLearner(),
                        "Your tutoring request for '" + pending.getTopic()
                                + "' with " + tutorName + " was declined because the time slot was removed."
                );
            }

            // Preserve historical session records by archiving the slot instead of hard-deleting it
            slot.setArchived(true);
            slot.setAvailable(false);
            timeSlotRepository.save(slot);
            return;
        }

        timeSlotRepository.delete(slot);
    }
}
