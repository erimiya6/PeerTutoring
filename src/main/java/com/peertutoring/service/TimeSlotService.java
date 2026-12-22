package com.peertutoring.service;

import com.peertutoring.dto.request.CreateTimeSlotRequest;
import com.peertutoring.dto.response.PagedResponse;
import com.peertutoring.dto.response.TimeSlotResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;

/**
 * Manages tutor availability time slots, overlap checks, and learner slot browsing.
 */
public interface TimeSlotService {

    TimeSlotResponse createSlot(Long currentUserId, CreateTimeSlotRequest request);

    TimeSlotResponse updateSlot(Long currentUserId, Long slotId, CreateTimeSlotRequest request);

    List<TimeSlotResponse> getMySlots(Long currentUserId);

    List<TimeSlotResponse> getTutorAvailableSlots(Long tutorProfileId);

    PagedResponse<TimeSlotResponse> browseAvailableSlots(String subjectName, Pageable pageable);

    void deleteMySlot(Long currentUserId, Long slotId);
}
