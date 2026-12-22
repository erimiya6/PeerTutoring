package com.peertutoring.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peertutoring.dto.request.CreateTimeSlotRequest;
import com.peertutoring.dto.request.RegisterRequest;
import com.peertutoring.dto.request.TutorProfileRequest;
import com.peertutoring.dto.request.UpdateTutorSubjectsRequest;
import com.peertutoring.entity.Subject;
import com.peertutoring.entity.TutorProfile;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TutorProfileAndSubjectIntegrationTest {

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
    private Subject dsaSubject;
    private Subject pythonSubject;

    @BeforeEach
    void setUp() {
        timeSlotRepository.deleteAll();
        tutorProfileRepository.deleteAll();
        userRepository.deleteAll();

        javaSubject = ensureSubject("Java Programming", "Core Java and Spring Boot");
        dsaSubject = ensureSubject("Data Structures and Algorithms", "Algorithms and problem solving");
        pythonSubject = ensureSubject("Python", "Python programming");
    }

    @AfterEach
    void tearDown() {
        timeSlotRepository.deleteAll();
        tutorProfileRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void tutorCreatesAndUpdatesOwnProfileAndSubjects() throws Exception {
        String rahulToken = registerAndGetToken("Rahul", "rahul@example.com", Role.TUTOR);

        TutorProfileRequest createRequest = new TutorProfileRequest(
                "Final-year CS student teaching Java and DSA.",
                Set.of(javaSubject.getId())
        );

        MvcResult createResult = mockMvc.perform(post("/api/tutors/profile")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Rahul"))
                .andExpect(jsonPath("$.bio").value("Final-year CS student teaching Java and DSA."))
                .andExpect(jsonPath("$.subjects", hasSize(1)))
                .andExpect(jsonPath("$.subjects[0].name").value("Java Programming"))
                .andReturn();

        Long profileId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asLong();

        // Update bio
        TutorProfileRequest updateRequest = new TutorProfileRequest(
                "Updated bio: 2+ years tutoring Java, Spring Boot, and DSA.",
                null
        );
        mockMvc.perform(put("/api/tutors/profile")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value("Updated bio: 2+ years tutoring Java, Spring Boot, and DSA."))
                .andExpect(jsonPath("$.subjects", hasSize(1)));

        // Update subjects and verify duplicate IDs in JSON collapse cleanly without duplicate DB rows
        String duplicateSubjectsJson = """
                {
                  "subjectIds": [%d, %d, %d]
                }
                """.formatted(javaSubject.getId(), javaSubject.getId(), dsaSubject.getId());

        mockMvc.perform(put("/api/tutors/me/subjects")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicateSubjectsJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects", hasSize(2)));

        TutorProfile persisted = tutorProfileRepository.findWithDetailsById(profileId).orElseThrow();
        assertThat(persisted.getSubjects()).hasSize(2);

        // Fetch my profile and public tutor subjects endpoint
        mockMvc.perform(get("/api/tutors/me/profile")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(profileId));

        mockMvc.perform(get("/api/tutors/" + profileId + "/subjects")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void learnerCannotCreateOrModifyTutorProfile() throws Exception {
        String learnerToken = registerAndGetToken("Student A", "studenta@example.com", Role.LEARNER);

        TutorProfileRequest request = new TutorProfileRequest("Learner trying to act as tutor.", Set.of());

        mockMvc.perform(post("/api/tutors/profile")
                        .header("Authorization", "Bearer " + learnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(put("/api/tutors/profile")
                        .header("Authorization", "Bearer " + learnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(put("/api/tutors/me/subjects")
                        .header("Authorization", "Bearer " + learnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTutorSubjectsRequest(Set.of(javaSubject.getId())))))
                .andExpect(status().isForbidden());
    }

    @Test
    void tutorUpdateOnlyAffectsAuthenticatedTutorsOwnProfile() throws Exception {
        String rahulToken = registerAndGetToken("Rahul", "rahul@example.com", Role.TUTOR);
        String priyaToken = registerAndGetToken("Priya", "priya@example.com", Role.TUTOR);

        mockMvc.perform(post("/api/tutors/profile")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TutorProfileRequest("Rahul original bio.", Set.of(javaSubject.getId())))))
                .andExpect(status().isCreated());

        // Priya has no profile yet, so PUT /api/tutors/profile cannot modify Rahul's profile
        mockMvc.perform(put("/api/tutors/profile")
                        .header("Authorization", "Bearer " + priyaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TutorProfileRequest("Priya trying update.", Set.of()))))
                .andExpect(status().isNotFound());

        // Rahul's profile remains unchanged
        mockMvc.perform(get("/api/tutors/me/profile")
                        .header("Authorization", "Bearer " + rahulToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value("Rahul original bio."));
    }

    @Test
    void learnerSearchesTutorsBySubjectAndViewsDetails() throws Exception {
        String rahulToken = registerAndGetToken("Rahul", "rahul@example.com", Role.TUTOR);
        String priyaToken = registerAndGetToken("Priya", "priya@example.com", Role.TUTOR);
        String learnerToken = registerAndGetToken("Student A", "studenta@example.com", Role.LEARNER);

        MvcResult rahulProfileResult = mockMvc.perform(post("/api/tutors/profile")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new TutorProfileRequest("Rahul teaches Java and DSA.", Set.of(javaSubject.getId(), dsaSubject.getId())))))
                .andExpect(status().isCreated())
                .andReturn();

        mockMvc.perform(post("/api/tutors/profile")
                        .header("Authorization", "Bearer " + priyaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new TutorProfileRequest("Priya teaches Python programming.", Set.of(pythonSubject.getId())))))
                .andExpect(status().isCreated());

        Long rahulProfileId = objectMapper.readTree(rahulProfileResult.getResponse().getContentAsString()).get("id").asLong();

        // Browse all subjects
        mockMvc.perform(get("/api/subjects")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)));

        // Search by subject partial name "Java"
        mockMvc.perform(get("/api/tutors")
                        .param("subject", "Java")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].name").value("Rahul"))
                .andExpect(jsonPath("$.totalElements").value(1));

        // Search by subjectId (Python)
        mockMvc.perform(get("/api/tutors")
                        .param("subjectId", String.valueOf(pythonSubject.getId()))
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].name").value("Priya"));

        // View individual tutor profile
        mockMvc.perform(get("/api/tutors/" + rahulProfileId)
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Rahul"))
                .andExpect(jsonPath("$.subjects", hasSize(2)));

        // Invalid sort property returns clean 400 Bad Request instead of 500
        mockMvc.perform(get("/api/tutors")
                        .param("sort", "nonExistentField")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Filter by open availability: initially neither tutor has open slots
        mockMvc.perform(get("/api/tutors")
                        .param("availableOnly", "true")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        // Publish one future slot for Rahul; now availableOnly + subject=Java returns Rahul only
        Instant start = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        mockMvc.perform(post("/api/tutors/me/slots")
                        .header("Authorization", "Bearer " + rahulToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTimeSlotRequest(start, start.plus(1, ChronoUnit.HOURS)))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/tutors")
                        .param("subject", "Java")
                        .param("availableOnly", "true")
                        .header("Authorization", "Bearer " + learnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].name").value("Rahul"));
    }

    private Subject ensureSubject(String name, String description) {
        return subjectRepository.findByNameIgnoreCase(name)
                .orElseGet(() -> subjectRepository.save(new Subject(name, description)));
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
}
