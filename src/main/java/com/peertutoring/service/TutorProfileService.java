package com.peertutoring.service;

import com.peertutoring.dto.request.TutorProfileRequest;
import com.peertutoring.dto.request.UpdateTutorSubjectsRequest;
import com.peertutoring.dto.response.PagedResponse;
import com.peertutoring.dto.response.TutorProfileResponse;
import org.springframework.data.domain.Pageable;

/**
 * Manages tutor profile creation, updates, subject assignment, and learner discovery.
 */
public interface TutorProfileService {

    TutorProfileResponse createMyProfile(Long currentUserId, TutorProfileRequest request);

    TutorProfileResponse updateMyProfile(Long currentUserId, TutorProfileRequest request);

    TutorProfileResponse updateMySubjects(Long currentUserId, UpdateTutorSubjectsRequest request);

    TutorProfileResponse getMyProfile(Long currentUserId);

    TutorProfileResponse getTutorProfileById(Long tutorProfileId);

    PagedResponse<TutorProfileResponse> browseTutors(
            Long subjectId,
            String subjectName,
            boolean availableOnly,
            Pageable pageable
    );
}
