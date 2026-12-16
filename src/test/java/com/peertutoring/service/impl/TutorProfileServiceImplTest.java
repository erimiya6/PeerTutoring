package com.peertutoring.service.impl;

import com.peertutoring.dto.request.TutorProfileRequest;
import com.peertutoring.dto.request.UpdateTutorSubjectsRequest;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TutorProfileServiceImplTest {

    @Mock
    private TutorProfileRepository tutorProfileRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SubjectRepository subjectRepository;

    @InjectMocks
    private TutorProfileServiceImpl tutorProfileService;

    @Test
    void createProfileSucceedsForTutor() {
        User tutor = createUser(1L, "Rahul", Role.TUTOR);
        Subject java = createSubject(10L, "Java Programming");
        TutorProfileRequest request = new TutorProfileRequest("Experienced Java & DSA mentor.", Set.of(10L));

        when(userRepository.findById(1L)).thenReturn(Optional.of(tutor));
        when(tutorProfileRepository.existsByUserId(1L)).thenReturn(false);
        when(subjectRepository.findAllById(Set.of(10L))).thenReturn(List.of(java));
        when(tutorProfileRepository.save(any(TutorProfile.class))).thenAnswer(inv -> {
            TutorProfile saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 100L);
            return saved;
        });

        TutorProfileResponse response = tutorProfileService.createMyProfile(1L, request);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.userId()).isEqualTo(1L);
        assertThat(response.name()).isEqualTo("Rahul");
        assertThat(response.subjects()).hasSize(1);
        assertThat(response.subjects().get(0).name()).isEqualTo("Java Programming");
    }

    @Test
    void createProfileRejectsLearner() {
        User learner = createUser(2L, "Student A", Role.LEARNER);
        when(userRepository.findById(2L)).thenReturn(Optional.of(learner));

        TutorProfileRequest request = new TutorProfileRequest("Trying to create tutor profile.", Set.of());

        assertThatThrownBy(() -> tutorProfileService.createMyProfile(2L, request))
                .isInstanceOf(ForbiddenOperationException.class)
                .hasMessageContaining("TUTOR");
    }

    @Test
    void createProfileRejectsDuplicateProfile() {
        User tutor = createUser(1L, "Rahul", Role.TUTOR);
        when(userRepository.findById(1L)).thenReturn(Optional.of(tutor));
        when(tutorProfileRepository.existsByUserId(1L)).thenReturn(true);

        TutorProfileRequest request = new TutorProfileRequest("Another bio attempt.", Set.of());

        assertThatThrownBy(() -> tutorProfileService.createMyProfile(1L, request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateSubjectsRejectsInvalidSubjectIds() {
        User tutor = createUser(1L, "Rahul", Role.TUTOR);
        TutorProfile profile = new TutorProfile(tutor, "Java tutor bio");
        when(tutorProfileRepository.findWithDetailsByUserId(1L)).thenReturn(Optional.of(profile));
        when(subjectRepository.findAllById(Set.of(10L, 999L))).thenReturn(List.of(createSubject(10L, "Java")));

        UpdateTutorSubjectsRequest request = new UpdateTutorSubjectsRequest(Set.of(10L, 999L));

        assertThatThrownBy(() -> tutorProfileService.updateMySubjects(1L, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");
    }

    private User createUser(Long id, String name, Role role) {
        User user = new User(name, name.toLowerCase() + "@example.com", "hashed", role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private Subject createSubject(Long id, String name) {
        Subject subject = new Subject(name, "Description");
        ReflectionTestUtils.setField(subject, "id", id);
        return subject;
    }
}
