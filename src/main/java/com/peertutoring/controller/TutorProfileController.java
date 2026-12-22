package com.peertutoring.controller;

import com.peertutoring.dto.request.TutorProfileRequest;
import com.peertutoring.dto.request.UpdateTutorSubjectsRequest;
import com.peertutoring.dto.response.PagedResponse;
import com.peertutoring.dto.response.SubjectResponse;
import com.peertutoring.dto.response.TutorProfileResponse;
import com.peertutoring.security.CustomUserDetails;
import com.peertutoring.service.SubjectService;
import com.peertutoring.service.TutorProfileService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for tutor profile management, subject assignments, and tutor directory browsing.
 */
@RestController
@RequestMapping("/api/tutors")
public class TutorProfileController {

    private final TutorProfileService tutorProfileService;
    private final SubjectService subjectService;

    public TutorProfileController(
            TutorProfileService tutorProfileService,
            SubjectService subjectService
    ) {
        this.tutorProfileService = tutorProfileService;
        this.subjectService = subjectService;
    }

    @PostMapping("/profile")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<TutorProfileResponse> createProfile(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody TutorProfileRequest request
    ) {
        TutorProfileResponse response = tutorProfileService.createMyProfile(principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/profile")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<TutorProfileResponse> updateProfile(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody TutorProfileRequest request
    ) {
        return ResponseEntity.ok(tutorProfileService.updateMyProfile(principal.getId(), request));
    }

    @GetMapping("/me/profile")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<TutorProfileResponse> getMyProfile(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(tutorProfileService.getMyProfile(principal.getId()));
    }

    @PutMapping("/me/subjects")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<TutorProfileResponse> updateMySubjects(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody UpdateTutorSubjectsRequest request
    ) {
        return ResponseEntity.ok(tutorProfileService.updateMySubjects(principal.getId(), request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<TutorProfileResponse>> browseTutors(
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) String subject,
            @RequestParam(defaultValue = "false") boolean availableOnly,
            @PageableDefault(size = 10, sort = "id") Pageable pageable
    ) {
        return ResponseEntity.ok(tutorProfileService.browseTutors(subjectId, subject, availableOnly, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TutorProfileResponse> getTutorById(@PathVariable Long id) {
        return ResponseEntity.ok(tutorProfileService.getTutorProfileById(id));
    }

    @GetMapping("/{id}/subjects")
    public ResponseEntity<List<SubjectResponse>> getTutorSubjects(@PathVariable Long id) {
        return ResponseEntity.ok(subjectService.getSubjectsByTutorProfileId(id));
    }
}
