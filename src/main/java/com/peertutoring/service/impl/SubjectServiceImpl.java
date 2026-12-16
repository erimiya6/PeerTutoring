package com.peertutoring.service.impl;

import com.peertutoring.dto.response.SubjectResponse;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.exception.ResourceNotFoundException;
import com.peertutoring.repository.SubjectRepository;
import com.peertutoring.repository.TutorProfileRepository;
import com.peertutoring.service.SubjectService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * Implements subject listing and tutor subject retrieval.
 */
@Service
@Transactional(readOnly = true)
public class SubjectServiceImpl implements SubjectService {

    private final SubjectRepository subjectRepository;
    private final TutorProfileRepository tutorProfileRepository;

    public SubjectServiceImpl(
            SubjectRepository subjectRepository,
            TutorProfileRepository tutorProfileRepository
    ) {
        this.subjectRepository = subjectRepository;
        this.tutorProfileRepository = tutorProfileRepository;
    }

    @Override
    public List<SubjectResponse> getAllSubjects() {
        return subjectRepository.findAllByOrderByNameAsc().stream()
                .map(SubjectResponse::from)
                .toList();
    }

    @Override
    public List<SubjectResponse> getSubjectsByTutorProfileId(Long tutorProfileId) {
        TutorProfile profile = tutorProfileRepository.findWithDetailsById(tutorProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor profile not found with id: " + tutorProfileId));

        return profile.getSubjects().stream()
                .map(SubjectResponse::from)
                .sorted(Comparator.comparing(SubjectResponse::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
