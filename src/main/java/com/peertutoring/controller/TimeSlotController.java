package com.peertutoring.controller;

import com.peertutoring.dto.request.CreateTimeSlotRequest;
import com.peertutoring.dto.response.PagedResponse;
import com.peertutoring.dto.response.TimeSlotResponse;
import com.peertutoring.security.CustomUserDetails;
import com.peertutoring.service.TimeSlotService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * REST endpoints for publishing, browsing, and deleting tutoring availability time slots.
 */
@RestController
@RequestMapping("/api")
public class TimeSlotController {

    private final TimeSlotService timeSlotService;

    public TimeSlotController(TimeSlotService timeSlotService) {
        this.timeSlotService = timeSlotService;
    }

    @PostMapping("/tutors/me/slots")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<TimeSlotResponse> createSlot(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody CreateTimeSlotRequest request
    ) {
        TimeSlotResponse response = timeSlotService.createSlot(principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/tutors/me/slots/{slotId}")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<TimeSlotResponse> updateSlot(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long slotId,
            @Valid @RequestBody CreateTimeSlotRequest request
    ) {
        return ResponseEntity.ok(timeSlotService.updateSlot(principal.getId(), slotId, request));
    }

    @GetMapping("/tutors/me/slots")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<List<TimeSlotResponse>> getMySlots(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(timeSlotService.getMySlots(principal.getId()));
    }

    @GetMapping("/tutors/{id}/slots")
    public ResponseEntity<List<TimeSlotResponse>> getTutorAvailableSlots(@PathVariable Long id) {
        return ResponseEntity.ok(timeSlotService.getTutorAvailableSlots(id));
    }

    @GetMapping("/slots/available")
    public ResponseEntity<PagedResponse<TimeSlotResponse>> browseAvailableSlots(
            @RequestParam(required = false) String subject,
            @PageableDefault(size = 10) Pageable pageable
    ) {
        return ResponseEntity.ok(timeSlotService.browseAvailableSlots(subject, pageable));
    }

    @DeleteMapping("/tutors/me/slots/{slotId}")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<Void> deleteMySlot(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long slotId
    ) {
        timeSlotService.deleteMySlot(principal.getId(), slotId);
        return ResponseEntity.noContent().build();
    }
}
