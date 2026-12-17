package com.peertutoring.service.impl;

import com.peertutoring.dto.response.SubjectResponse;
import com.peertutoring.entity.Subject;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.exception.ResourceNotFoundException;
import com.peertutoring.repository.SubjectRepository;
import com.peertutoring.repository.TutorProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubjectServiceImplTest {

    @Mock
    private SubjectRepository subjectRepository;

    @Mock
    private TutorProfileRepository tutorProfileRepository;

    @InjectMocks
    private SubjectServiceImpl subjectService;

    @Test
    void getAllSubjectsReturnsSortedList() {
        Subject dsa = new Subject("Data Structures", "DSA");
        Subject java = new Subject("Java Programming", "Core Java");
        when(subjectRepository.findAllByOrderByNameAsc()).thenReturn(List.of(dsa, java));

        List<SubjectResponse> result = subjectService.getAllSubjects();

        assertThat(result).extracting(SubjectResponse::name).containsExactly("Data Structures", "Java Programming");
    }

    @Test
    void getSubjectsByTutorProfileIdReturnsSortedSubjectsAndThrowsIfMissing() {
        User tutor = new User("Rahul", "rahul@example.com", "hashed", Role.TUTOR);
        TutorProfile profile = new TutorProfile(tutor, "Java & Python");
        profile.replaceSubjects(List.of(new Subject("Python", "Py"), new Subject("Java", "Java")));

        when(tutorProfileRepository.findWithDetailsById(10L)).thenReturn(Optional.of(profile));
        when(tutorProfileRepository.findWithDetailsById(999L)).thenReturn(Optional.empty());

        List<SubjectResponse> subjects = subjectService.getSubjectsByTutorProfileId(10L);
        assertThat(subjects).extracting(SubjectResponse::name).containsExactly("Java", "Python");

        assertThatThrownBy(() -> subjectService.getSubjectsByTutorProfileId(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
