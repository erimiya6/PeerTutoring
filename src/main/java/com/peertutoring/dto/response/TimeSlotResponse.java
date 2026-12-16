package com.peertutoring.dto.response;

import com.peertutoring.entity.TimeSlot;
import com.peertutoring.entity.TutorProfile;

import java.time.Instant;

/**
 * API representation of a tutor's availability time slot.
 */
public record TimeSlotResponse(
        Long id,
        Long tutorProfileId,
        String tutorName,
        Instant startTime,
        Instant endTime,
        boolean available,
        Instant createdAt
) {
    public static TimeSlotResponse from(TimeSlot slot) {
        TutorProfile profile = slot.getTutorProfile();
        return new TimeSlotResponse(
                slot.getId(),
                profile.getId(),
                profile.getUser().getName(),
                slot.getStartTime(),
                slot.getEndTime(),
                slot.isAvailable() && !slot.isArchived(),
                slot.getCreatedAt()
        );
    }
}
