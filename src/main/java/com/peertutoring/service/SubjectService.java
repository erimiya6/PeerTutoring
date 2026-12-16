package com.peertutoring.service;

import com.peertutoring.dto.response.SubjectResponse;

import java.util.List;

/**
 * Provides read access to platform subjects and subjects taught by a specific tutor.
 */
public interface SubjectService {

    List<SubjectResponse> getAllSubjects();

    List<SubjectResponse> getSubjectsByTutorProfileId(Long tutorProfileId);
}
