package com.peertutoring.service.impl;

import com.peertutoring.dto.request.TutorProfileRequest;
import com.peertutoring.dto.request.UpdateTutorSubjectsRequest;
import com.peertutoring.dto.response.PagedResponse;
import com.peertutoring.dto.response.TutorProfileResponse;
import com.peertutoring.entity.Subject;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.exception.ConflictException;
import com.peertutoring.exception.ForbiddenOperationException;
import com.peertutoring.exception.ResourceNotFoundException;
import com.peertutoring.repository.SubjectRepository;
import com.peertutoring.repository.TutorProfileRepository;
import com.peertutoring.repository.UserRepository;
import com.peertutoring.service.TutorProfileService;
import com.peertutoring.util.SortUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Implements tutor profile management, subject validation, ownership checks, and tutor discovery.
 */
@Service
public class TutorProfileServiceImpl implements TutorProfileService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "createdAt", "updatedAt");

    private final TutorProfileRepository tutorProfileRepository;
    private final UserRepository userRepository;
    private final SubjectRepository subjectRepository;

    public TutorProfileServiceImpl(
            TutorProfileRepository tutorProfileRepository,
            UserRepository userRepository,
            SubjectRepository subjectRepository
    ) {
        this.tutorProfileRepository = tutorProfileRepository;
        this.userRepository = userRepository;
        this.subjectRepository = subjectRepository;
    }

    @Override
    @Transactional
    public TutorProfileResponse createMyProfile(Long currentUserId, TutorProfileRequest request) {
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));

        if (user.getRole() != Role.TUTOR) {
            throw new ForbiddenOperationException("Only users with the TUTOR role can create a tutor profile.");
        }

        if (tutorProfileRepository.existsByUserId(currentUserId)) {
            throw new ConflictException("Tutor profile already exists. Use PUT /api/tutors/profile to update it.");
        }

        TutorProfile profile = new TutorProfile(user, request.bio().trim());
        if (request.subjectIds() != null && !request.subjectIds().isEmpty()) {
            profile.replaceSubjects(resolveSubjects(request.subjectIds()));
        }

        TutorProfile saved = tutorProfileRepository.save(profile);
        return TutorProfileResponse.from(saved);
    }

    @Override
    @Transactional
    public TutorProfileResponse updateMyProfile(Long currentUserId, TutorProfileRequest request) {
        TutorProfile profile = tutorProfileRepository.findWithDetailsByUserId(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor profile not found. Please create one first."));

        verifyOwnership(profile, currentUserId);
        profile.setBio(request.bio().trim());

        if (request.subjectIds() != null) {
            profile.replaceSubjects(resolveSubjects(request.subjectIds()));
        }

        TutorProfile updated = tutorProfileRepository.save(profile);
        return TutorProfileResponse.from(updated);
    }

    @Override
    @Transactional
    public TutorProfileResponse updateMySubjects(Long currentUserId, UpdateTutorSubjectsRequest request) {
        TutorProfile profile = tutorProfileRepository.findWithDetailsByUserId(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor profile not found. Please create one first."));

        verifyOwnership(profile, currentUserId);
        profile.replaceSubjects(resolveSubjects(request.subjectIds()));

        TutorProfile updated = tutorProfileRepository.save(profile);
        return TutorProfileResponse.from(updated);
    }

    @Override
    @Transactional(readOnly = true)
    public TutorProfileResponse getMyProfile(Long currentUserId) {
        TutorProfile profile = tutorProfileRepository.findWithDetailsByUserId(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor profile not found."));
        return TutorProfileResponse.from(profile);
    }

    @Override
    @Transactional(readOnly = true)
    public TutorProfileResponse getTutorProfileById(Long tutorProfileId) {
        TutorProfile profile = tutorProfileRepository.findWithDetailsById(tutorProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor profile not found with id: " + tutorProfileId));
        return TutorProfileResponse.from(profile);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<TutorProfileResponse> browseTutors(
            Long subjectId,
            String subjectName,
            boolean availableOnly,
            Pageable pageable
    ) {
        SortUtils.validateSortFields(pageable, ALLOWED_SORT_FIELDS);
        Instant now = Instant.now();
        Page<TutorProfile> profiles;
        if (subjectId != null) {
            profiles = tutorProfileRepository.findBySubjectId(subjectId, availableOnly, now, pageable);
        } else if (subjectName != null && !subjectName.isBlank()) {
            profiles = tutorProfileRepository.findBySubjectNameContaining(
                    subjectName.trim(),
                    availableOnly,
                    now,
                    pageable
            );
        } else {
            profiles = tutorProfileRepository.findAllProfiles(availableOnly, now, pageable);
        }

        Page<TutorProfileResponse> responsePage = profiles.map(TutorProfileResponse::from);
        return PagedResponse.from(responsePage);
    }

    private Set<Subject> resolveSubjects(Set<Long> requestedIds) {
        if (requestedIds == null || requestedIds.isEmpty()) {
            return Set.of();
        }

        List<Subject> foundSubjects = subjectRepository.findAllById(requestedIds);
        if (foundSubjects.size() != requestedIds.size()) {
            Set<Long> foundIds = foundSubjects.stream()
                    .map(Subject::getId)
                    .collect(Collectors.toSet());
            List<Long> missingIds = requestedIds.stream()
                    .filter(id -> !foundIds.contains(id))
                    .sorted()
                    .toList();
            throw new ResourceNotFoundException("Invalid subject ID(s): " + missingIds);
        }
        return new LinkedHashSet<>(foundSubjects);
    }

    private void verifyOwnership(TutorProfile profile, Long currentUserId) {
        if (!profile.getUser().getId().equals(currentUserId)) {
            throw new ForbiddenOperationException("You do not have permission to modify another tutor's profile.");
        }
    }
}
