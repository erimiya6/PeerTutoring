package com.peertutoring.dto.response;

import com.peertutoring.entity.SessionRequest;
import com.peertutoring.entity.Subject;
import com.peertutoring.entity.TimeSlot;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.entity.User;
import com.peertutoring.enums.SessionStatus;

import java.time.Instant;
import java.util.List;

/**
 * API representation of a tutoring session request or historical session record.
 */
public record SessionRequestResponse(
        Long id,
        Long slotId,
        Long learnerId,
        String learnerName,
        Long tutorProfileId,
        Long tutorUserId,
        String tutorName,
        List<String> subjects,
        Instant startTime,
        Instant endTime,
        String topic,
        String learningGoal,
        SessionStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static SessionRequestResponse from(SessionRequest request) {
        TimeSlot slot = request.getTimeSlot();
        TutorProfile tutorProfile = slot.getTutorProfile();
        User tutorUser = tutorProfile.getUser();
        User learner = request.getLearner();

        List<String> subjectNames = tutorProfile.getSubjects().stream()
                .map(Subject::getName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();

        return new SessionRequestResponse(
                request.getId(),
                slot.getId(),
                learner.getId(),
                learner.getName(),
                tutorProfile.getId(),
                tutorUser.getId(),
                tutorUser.getName(),
                subjectNames,
                slot.getStartTime(),
                slot.getEndTime(),
                request.getTopic(),
                request.getLearningGoal(),
                request.getStatus(),
                request.getCreatedAt(),
                request.getUpdatedAt()
        );
    }
}
