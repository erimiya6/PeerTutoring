package com.peertutoring.controller;

import com.peertutoring.dto.request.CreateSessionRequest;
import com.peertutoring.dto.response.SessionRequestResponse;
import com.peertutoring.enums.SessionStatus;
import com.peertutoring.security.CustomUserDetails;
import com.peertutoring.service.SessionRequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for session requests, decisions, cancellations, completion, and session history.
 */
@RestController
@RequestMapping("/api")
public class SessionRequestController {

    private final SessionRequestService sessionRequestService;

    public SessionRequestController(SessionRequestService sessionRequestService) {
        this.sessionRequestService = sessionRequestService;
    }

    @PostMapping("/slots/{slotId}/requests")
    @PreAuthorize("hasRole('LEARNER')")
    public ResponseEntity<SessionRequestResponse> createRequest(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long slotId,
            @Valid @RequestBody CreateSessionRequest request
    ) {
        SessionRequestResponse response = sessionRequestService.createRequest(principal.getId(), slotId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/learners/me/requests")
    @PreAuthorize("hasRole('LEARNER')")
    public ResponseEntity<List<SessionRequestResponse>> getLearnerRequests(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) SessionStatus status
    ) {
        return ResponseEntity.ok(sessionRequestService.getLearnerRequests(principal.getId(), status));
    }

    @GetMapping("/tutors/me/requests")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<List<SessionRequestResponse>> getTutorRequests(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) SessionStatus status
    ) {
        return ResponseEntity.ok(sessionRequestService.getTutorRequests(principal.getId(), status));
    }

    @GetMapping("/requests/{id}")
    public ResponseEntity<SessionRequestResponse> getRequestById(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(sessionRequestService.getRequestById(principal.getId(), id));
    }

    @PatchMapping("/requests/{id}/accept")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<SessionRequestResponse> acceptRequest(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(sessionRequestService.acceptRequest(principal.getId(), id));
    }

    @PatchMapping("/requests/{id}/decline")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<SessionRequestResponse> declineRequest(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(sessionRequestService.declineRequest(principal.getId(), id));
    }

    @PatchMapping("/requests/{id}/cancel")
    public ResponseEntity<SessionRequestResponse> cancelSession(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(sessionRequestService.cancelSession(principal.getId(), id));
    }

    @PatchMapping("/requests/{id}/complete")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<SessionRequestResponse> completeSession(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(sessionRequestService.completeSession(principal.getId(), id));
    }

    @GetMapping("/learners/me/sessions")
    @PreAuthorize("hasRole('LEARNER')")
    public ResponseEntity<List<SessionRequestResponse>> getLearnerSessionHistory(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) SessionStatus status
    ) {
        return ResponseEntity.ok(sessionRequestService.getLearnerSessionHistory(principal.getId(), status));
    }

    @GetMapping("/tutors/me/sessions")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<List<SessionRequestResponse>> getTutorSessionHistory(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) SessionStatus status
    ) {
        return ResponseEntity.ok(sessionRequestService.getTutorSessionHistory(principal.getId(), status));
    }
}
