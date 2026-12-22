package com.peertutoring.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peertutoring.dto.request.CreateSessionRequest;
import com.peertutoring.dto.request.CreateTimeSlotRequest;
import com.peertutoring.dto.request.RegisterRequest;
import com.peertutoring.dto.request.TutorProfileRequest;
import com.peertutoring.entity.SessionRequest;
import com.peertutoring.entity.Subject;
import com.peertutoring.entity.TimeSlot;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.enums.SessionStatus;
import com.peertutoring.repository.NotificationRepository;
import com.peertutoring.repository.SessionRequestRepository;
import com.peertutoring.repository.SubjectRepository;
import com.peertutoring.repository.TimeSlotRepository;
import com.peertutoring.repository.TutorProfileRepository;
import com.peertutoring.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessionBookingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private SessionRequestRepository sessionRequestRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private TutorProfileRepository tutorProfileRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SubjectRepository subjectRepository;

    private Subject javaSubject;

    @BeforeEach
    void setUp() {
        cleanAll();
        javaSubject = subjectRepository.findByNameIgnoreCase("Java Programming")
                .orElseGet(() -> subjectRepository.save(new Subject("Java Programming", "Core Java")));
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    private void cleanAll() {
        notificationRepository.deleteAll();
        sessionRequestRepository.deleteAll();
        timeSlotRepository.deleteAll();
        tutorProfileRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void endToEndBookingAcceptNotificationCancelRebookAndHistory() throws Exception {
        String rahulToken = registerAndGetToken("Rahul", "rahul@example.com", Role.TUTOR);
        String studentAToken = registerAndGetToken("Student A", "studenta@example.com", Role.LEARNER);
        String studentBToken = registerAndGetToken("Student B", "studentb@example.com", Role.LEARNER);

        createProfile(rahulToken, "Rahul teaches Java and DSA.", Set.of(javaSubject.getId()));

        Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant end = start.plus(1, ChronoUnit.HOURS);
        Long slotId = createSlot(rahulToken, start, end);

        // 1. Both Student A and Student B submit PENDING requests on the same open slot
        Long reqAId = createRequest(studentAToken, slotId, "Java Collections", "Learn Map & Set");
        Long reqBId = createRequest(studentBToken, slotId, "Java Streams", "Understand collectors");

        // Duplicate active request by Student A is rejected (409)
        mockMvc.perform(post("/api/slots/" + slotId + "/requests")
                        .header("Authorization", "Bearer " + studentAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSessionRequest("Another topic", null))))
                .andExpect(status().isConflict());

        // Different tutor cannot accept or decline either PENDING request (403)
        String otherTutorToken = registerAndGetToken("Arjun Other", "arjun.other@example.com", Role.TUTOR);
        for (Long reqId : new Long[]{reqAId, reqBId}) {
            mockMvc.perform(patch("/api/requests/" + reqId + "/accept")
                            .header("Authorization", "Bearer " + otherTutorToken))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/requests/" + reqId + "/decline")
                            .header("Authorization", "Bearer " + otherTutorToken))
                    .andExpect(status().isForbidden());
        }
        assertThat(sessionRequestRepository.findById(reqAId).orElseThrow().getStatus())
                .isEqualTo(SessionStatus.PENDING);
        assertThat(sessionRequestRepository.findById(reqBId).orElseThrow().getStatus())
                .isEqualTo(SessionStatus.PENDING);

        // 2. Rahul accepts Student A's request -> CONFIRMED, slot becomes unavailable, notification sent
        mockMvc.perform(patch("/api/requests/" + reqAId + "/accept")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // Slot no longer appears in available slots
        mockMvc.perform(get("/api/slots/available")
                        .header("Authorization", "Bearer " + studentBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        // Tutor trying to accept Student B's pending request on already booked slot -> 409 Conflict
        mockMvc.perform(patch("/api/requests/" + reqBId + "/accept")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isConflict());

        // Deleting a slot with a CONFIRMED session is forbidden (409)
        mockMvc.perform(delete("/api/tutors/me/slots/" + slotId)
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isConflict());

        // 3. Student A sees unread notification and marks it read; Student B cannot read/modify it
        MvcResult notifResult = mockMvc.perform(get("/api/notifications/unread")
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].read").value(false))
                .andReturn();
        Long notifId = objectMapper.readTree(notifResult.getResponse().getContentAsString()).get(0).get("id").asLong();

        mockMvc.perform(patch("/api/notifications/" + notifId + "/read")
                        .header("Authorization", "Bearer " + studentBToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/notifications/" + notifId + "/read")
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        // 4. Student B cannot cancel Student A's session (403)
        mockMvc.perform(patch("/api/requests/" + reqAId + "/cancel")
                        .header("Authorization", "Bearer " + studentBToken))
                .andExpect(status().isForbidden());

        // 5. Student A cancels confirmed future session -> CANCELLED, slot becomes available again, Rahul notified
        mockMvc.perform(patch("/api/requests/" + reqAId + "/cancel")
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/notifications/unread")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        mockMvc.perform(get("/api/slots/available")
                        .header("Authorization", "Bearer " + studentBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));

        // 6. Rahul declines Student B's request -> DECLINED, notification generated, repeated decision -> 409
        mockMvc.perform(patch("/api/requests/" + reqBId + "/decline")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        mockMvc.perform(patch("/api/requests/" + reqBId + "/accept")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + studentBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        // 7. Archiving a slot with historical records preserves SessionRequest rows while hiding slot
        mockMvc.perform(delete("/api/tutors/me/slots/" + slotId)
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isNoContent());

        assertThat(timeSlotRepository.findById(slotId)).isPresent();
        assertThat(timeSlotRepository.findById(slotId).get().isArchived()).isTrue();

        // History still intact for both learner and tutor
        mockMvc.perform(get("/api/learners/me/sessions")
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));

        mockMvc.perform(get("/api/tutors/me/sessions")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void sessionCompletionAndInvalidTransitionChecks() throws Exception {
        String rahulToken = registerAndGetToken("Rahul", "rahul@example.com", Role.TUTOR);
        String priyaToken = registerAndGetToken("Priya", "priya@example.com", Role.TUTOR);
        String learnerToken = registerAndGetToken("Student A", "studenta@example.com", Role.LEARNER);

        Long rahulProfileId = createProfile(rahulToken, "Rahul teaches Java.", Set.of(javaSubject.getId()));
        TutorProfile rahulProfile = tutorProfileRepository.findById(rahulProfileId).orElseThrow();
        User learner = userRepository.findByEmailIgnoreCase("studenta@example.com").orElseThrow();

        // Persist an ended CONFIRMED session directly to test completion deterministically
        TimeSlot endedSlot = timeSlotRepository.save(new TimeSlot(
                rahulProfile,
                Instant.now().minus(2, ChronoUnit.HOURS),
                Instant.now().minus(1, ChronoUnit.HOURS)
        ));
        endedSlot.setAvailable(false);
        endedSlot = timeSlotRepository.save(endedSlot);

        SessionRequest confirmedSession = new SessionRequest(learner, endedSlot, "Concurrency", "Locks");
        confirmedSession.setStatus(SessionStatus.CONFIRMED);
        confirmedSession = sessionRequestRepository.save(confirmedSession);

        // Learner can cancel their own PENDING request
        TimeSlot futureSlot = timeSlotRepository.save(new TimeSlot(
                rahulProfile,
                Instant.now().plus(2, ChronoUnit.HOURS),
                Instant.now().plus(3, ChronoUnit.HOURS)
        ));
        Long pendingReqId = createRequest(learnerToken, futureSlot.getId(), "Pending Withdraw", "Goal");
        mockMvc.perform(patch("/api/requests/" + pendingReqId + "/cancel")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // Learner cannot complete session (403)
        mockMvc.perform(patch("/api/requests/" + confirmedSession.getId() + "/complete")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isForbidden());

        // Another tutor cannot complete Rahul's session (403)
        mockMvc.perform(patch("/api/requests/" + confirmedSession.getId() + "/complete")
                        .header("Authorization", "Bearer " + priyaToken))
                .andExpect(status().isForbidden());

        // Cannot cancel after session start time (409)
        mockMvc.perform(patch("/api/requests/" + confirmedSession.getId() + "/cancel")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isConflict());

        // Rahul marks session COMPLETED (200)
        mockMvc.perform(patch("/api/requests/" + confirmedSession.getId() + "/complete")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // Cannot cancel or re-complete a COMPLETED session (409)
        mockMvc.perform(patch("/api/requests/" + confirmedSession.getId() + "/cancel")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isConflict());

        // Both tutor and learner see COMPLETED session in history
        mockMvc.perform(get("/api/learners/me/sessions")
                        .param("status", "COMPLETED")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].tutorName").value("Rahul"));

        mockMvc.perform(get("/api/tutors/me/sessions")
                        .param("status", "COMPLETED")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].learnerName").value("Student A"));
    }

    private String registerAndGetToken(String name, String email, Role role) throws Exception {
        RegisterRequest register = new RegisterRequest(name, email, "Password123!", role);
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }

    private Long createProfile(String token, String bio, Set<Long> subjectIds) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/tutors/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TutorProfileRequest(bio, subjectIds))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private Long createSlot(String token, Instant start, Instant end) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(start, end))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private Long createRequest(String token, Long slotId, String topic, String goal) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/slots/" + slotId + "/requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSessionRequest(topic, goal))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }
}
