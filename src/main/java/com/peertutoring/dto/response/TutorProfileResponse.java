package com.peertutoring.dto.response;

import com.peertutoring.entity.TutorProfile;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Public-safe representation of a tutor's profile and the subjects they teach.
 */
public record TutorProfileResponse(
        Long id,
        Long userId,
        String name,
        String bio,
        List<SubjectResponse> subjects,
        Instant createdAt,
        Instant updatedAt
) {
    public static TutorProfileResponse from(TutorProfile profile) {
        List<SubjectResponse> subjectList = profile.getSubjects().stream()
                .map(SubjectResponse::from)
                .sorted(Comparator.comparing(SubjectResponse::name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        return new TutorProfileResponse(
                profile.getId(),
                profile.getUser().getId(),
                profile.getUser().getName(),
                profile.getBio(),
                subjectList,
                profile.getCreatedAt(),
                profile.getUpdatedAt()
        );
    }
}
