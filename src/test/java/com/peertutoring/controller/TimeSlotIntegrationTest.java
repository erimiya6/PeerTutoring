package com.peertutoring.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peertutoring.dto.request.CreateTimeSlotRequest;
import com.peertutoring.dto.request.RegisterRequest;
import com.peertutoring.dto.request.TutorProfileRequest;
import com.peertutoring.entity.Subject;
import com.peertutoring.enums.Role;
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

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TimeSlotIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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
        timeSlotRepository.deleteAll();
        tutorProfileRepository.deleteAll();
        userRepository.deleteAll();

        javaSubject = subjectRepository.findByNameIgnoreCase("Java Programming")
                .orElseGet(() -> subjectRepository.save(new Subject("Java Programming", "Core Java")));
    }

    @AfterEach
    void tearDown() {
        timeSlotRepository.deleteAll();
        tutorProfileRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void createValidAndAdjacentSlotsWhileRejectingOverlapAndInvalidRanges() throws Exception {
        String rahulToken = registerAndGetToken("Rahul", "rahul@example.com", Role.TUTOR);
        Long rahulProfileId = createProfile(rahulToken, "Rahul teaches Java and DSA.", Set.of(javaSubject.getId()));

        Instant base = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant tenAm = base;
        Instant elevenAm = base.plus(1, ChronoUnit.HOURS);
        Instant twelvePm = base.plus(2, ChronoUnit.HOURS);
        Instant tenThirtyAm = base.plus(30, ChronoUnit.MINUTES);
        Instant elevenThirtyAm = base.plus(90, ChronoUnit.MINUTES);

        // 1. Valid slot: 10:00 - 11:00 -> 201 Created
        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(tenAm, elevenAm))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.tutorProfileId").value(rahulProfileId));

        // 2. Overlapping slot: 10:30 - 11:30 -> 409 Conflict
        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(tenThirtyAm, elevenThirtyAm))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // 3. Adjacent slot: 11:00 - 12:00 -> 201 Created (allowed!)
        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(elevenAm, twelvePm))))
                .andExpect(status().isCreated());

        // 4. Invalid range (end before start) -> 400 Bad Request
        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(twelvePm, elevenAm))))
                .andExpect(status().isBadRequest());

        // 5. Past time slot -> 400 Bad Request
        Instant pastStart = Instant.now().minus(2, ChronoUnit.HOURS);
        Instant pastEnd = Instant.now().minus(1, ChronoUnit.HOURS);
        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(pastStart, pastEnd))))
                .andExpect(status().isBadRequest());

        // 6. Tutor views own slots (2 slots ordered by startTime)
        mockMvc.perform(get("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void learnerBrowsesAvailableSlotsAndCannotManageSlots() throws Exception {
        String rahulToken = registerAndGetToken("Rahul", "rahul@example.com", Role.TUTOR);
        String priyaToken = registerAndGetToken("Priya", "priya@example.com", Role.TUTOR);
        String learnerToken = registerAndGetToken("Student A", "studenta@example.com", Role.LEARNER);

        Long rahulProfileId = createProfile(rahulToken, "Rahul teaches Java.", Set.of(javaSubject.getId()));
        createProfile(priyaToken, "Priya teaches general CS.", Set.of());

        Instant start = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant end = start.plus(1, ChronoUnit.HOURS);

        // Both tutors publish the same time range independently (no cross-tutor conflict)
        MvcResult rahulSlotResult = mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(start, end))))
                .andExpect(status().isCreated())
                .andReturn();
        Long rahulSlotId = objectMapper.readTree(rahulSlotResult.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + priyaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(start, end))))
                .andExpect(status().isCreated());

        // Learner tries to create a slot -> 403 Forbidden
        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + learnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(start.plus(3, ChronoUnit.HOURS), end.plus(3, ChronoUnit.HOURS)))))
                .andExpect(status().isForbidden());

        // Priya tries to delete Rahul's slot -> 403 Forbidden
        mockMvc.perform(delete("/api/tutors/me/slots/" + rahulSlotId)
                        .header("Authorization", "Bearer " + priyaToken))
                .andExpect(status().isForbidden());

        // Learner views Rahul's available slots
        mockMvc.perform(get("/api/tutors/" + rahulProfileId + "/slots")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        // Learner browses all available slots filtered by subject=Java (only Rahul matches)
        mockMvc.perform(get("/api/slots/available")
                        .param("subject", "Java")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].tutorName").value("Rahul"));

        // Rahul deletes his own slot -> 204 No Content
        mockMvc.perform(delete("/api/tutors/me/slots/" + rahulSlotId)
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/tutors/" + rahulProfileId + "/slots")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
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
}
