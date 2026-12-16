package com.peertutoring.service;

import com.peertutoring.dto.request.CreateSessionRequest;
import com.peertutoring.dto.response.SessionRequestResponse;
import com.peertutoring.enums.SessionStatus;

import java.util.List;

/**
 * Manages the tutoring session booking lifecycle: request, accept, decline, cancel, complete, and history.
 */
public interface SessionRequestService {

    SessionRequestResponse createRequest(Long learnerId, Long slotId, CreateSessionRequest request);

    SessionRequestResponse acceptRequest(Long tutorUserId, Long requestId);

    SessionRequestResponse declineRequest(Long tutorUserId, Long requestId);

    SessionRequestResponse cancelSession(Long currentUserId, Long requestId);

    SessionRequestResponse completeSession(Long tutorUserId, Long requestId);

    SessionRequestResponse getRequestById(Long currentUserId, Long requestId);

    List<SessionRequestResponse> getLearnerRequests(Long learnerId, SessionStatus status);

    List<SessionRequestResponse> getTutorRequests(Long tutorUserId, SessionStatus status);

    List<SessionRequestResponse> getLearnerSessionHistory(Long learnerId, SessionStatus status);

    List<SessionRequestResponse> getTutorSessionHistory(Long tutorUserId, SessionStatus status);
}
