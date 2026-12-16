package com.peertutoring.dto.response;

import com.peertutoring.entity.Subject;

/**
 * API representation of an academic subject.
 */
public record SubjectResponse(
        Long id,
        String name,
        String description
) {
    public static SubjectResponse from(Subject subject) {
        return new SubjectResponse(
                subject.getId(),
                subject.getName(),
                subject.getDescription()
        );
    }
}
