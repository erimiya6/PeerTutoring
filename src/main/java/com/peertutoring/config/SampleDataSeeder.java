package com.peertutoring.config;

import com.peertutoring.entity.Notification;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * Seeds sample tutors, learners, slots, session states, and notifications for demonstration
 * when the database has no users yet (disabled in the {@code test} profile).
 */
@Component
@Order(2)
@Profile("!test")
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true", matchIfMissing = true)
public class SampleDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SampleDataSeeder.class);

    private final UserRepository userRepository;
    private final TutorProfileRepository tutorProfileRepository;
    private final SubjectRepository subjectRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final SessionRequestRepository sessionRequestRepository;
    private final NotificationRepository notificationRepository;
    private final PasswordEncoder passwordEncoder;
    private final String demoPassword;

    public SampleDataSeeder(
            UserRepository userRepository,
            TutorProfileRepository tutorProfileRepository,
            SubjectRepository subjectRepository,
            TimeSlotRepository timeSlotRepository,
            SessionRequestRepository sessionRequestRepository,
            NotificationRepository notificationRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.seed.demo-password}") String demoPassword
    ) {
        this.userRepository = userRepository;
        this.tutorProfileRepository = tutorProfileRepository;
        this.subjectRepository = subjectRepository;
        this.timeSlotRepository = timeSlotRepository;
        this.sessionRequestRepository = sessionRequestRepository;
        this.notificationRepository = notificationRepository;
        this.passwordEncoder = passwordEncoder;
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }

        Subject java = requireSubject("Java Programming");
        Subject dsa = requireSubject("Data Structures and Algorithms");
        Subject python = requireSubject("Python");
        Subject ml = requireSubject("Machine Learning");
        Subject dbms = requireSubject("Database Management Systems");
        Subject networks = requireSubject("Computer Networks");

        String encodedPassword = passwordEncoder.encode(demoPassword);

        // Tutors
        User rahul = userRepository.save(new User("Rahul", "rahul@peertutoring.dev", encodedPassword, Role.TUTOR));
        User priya = userRepository.save(new User("Priya", "priya@peertutoring.dev", encodedPassword, Role.TUTOR));
        User arjun = userRepository.save(new User("Arjun", "arjun@peertutoring.dev", encodedPassword, Role.TUTOR));

        TutorProfile rahulProfile = createProfile(
                rahul,
                "Senior CS student passionate about Java, Spring Boot, and competitive programming.",
                Set.of(java, dsa)
        );
        TutorProfile priyaProfile = createProfile(
                priya,
                "AI/ML researcher helping peers master Python and practical Machine Learning.",
                Set.of(python, ml)
        );
        TutorProfile arjunProfile = createProfile(
                arjun,
                "Systems enthusiast tutoring SQL normalization, indexing, and TCP/IP networking.",
                Set.of(dbms, networks)
        );

        // Learners
        User studentA = userRepository.save(new User("Student A", "student.a@peertutoring.dev", encodedPassword, Role.LEARNER));
        User studentB = userRepository.save(new User("Student B", "student.b@peertutoring.dev", encodedPassword, Role.LEARNER));
        User studentC = userRepository.save(new User("Student C", "student.c@peertutoring.dev", encodedPassword, Role.LEARNER));

        Instant baseFuture = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

        // Rahul's slots: available, pending, confirmed, completed
        TimeSlot rahulOpenSlot = timeSlotRepository.save(new TimeSlot(rahulProfile, baseFuture, baseFuture.plus(1, ChronoUnit.HOURS)));
        TimeSlot rahulPendingSlot = timeSlotRepository.save(new TimeSlot(rahulProfile, baseFuture.plus(2, ChronoUnit.HOURS), baseFuture.plus(3, ChronoUnit.HOURS)));
        TimeSlot rahulConfirmedSlot = timeSlotRepository.save(new TimeSlot(rahulProfile, baseFuture.plus(4, ChronoUnit.HOURS), baseFuture.plus(5, ChronoUnit.HOURS)));
        rahulConfirmedSlot.setAvailable(false);
        timeSlotRepository.save(rahulConfirmedSlot);

        TimeSlot rahulPastSlot = timeSlotRepository.save(new TimeSlot(
                rahulProfile,
                Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS),
                Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS).plus(1, ChronoUnit.HOURS)
        ));
        rahulPastSlot.setAvailable(false);
        timeSlotRepository.save(rahulPastSlot);

        // Priya's slots: available + declined request on open slot
        TimeSlot priyaOpenSlot = timeSlotRepository.save(new TimeSlot(priyaProfile, baseFuture.plus(1, ChronoUnit.DAYS), baseFuture.plus(1, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS)));
        TimeSlot priyaDeclinedSlot = timeSlotRepository.save(new TimeSlot(priyaProfile, baseFuture.plus(1, ChronoUnit.DAYS).plus(2, ChronoUnit.HOURS), baseFuture.plus(1, ChronoUnit.DAYS).plus(3, ChronoUnit.HOURS)));

        // Arjun's slots: available + cancelled session (slot released and available again)
        TimeSlot arjunOpenSlot = timeSlotRepository.save(new TimeSlot(arjunProfile, baseFuture.plus(2, ChronoUnit.DAYS), baseFuture.plus(2, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS)));
        TimeSlot arjunCancelledSlot = timeSlotRepository.save(new TimeSlot(arjunProfile, baseFuture.plus(2, ChronoUnit.DAYS).plus(2, ChronoUnit.HOURS), baseFuture.plus(2, ChronoUnit.DAYS).plus(3, ChronoUnit.HOURS)));

        // Sample requests covering all statuses
        sessionRequestRepository.save(new SessionRequest(studentB, rahulPendingSlot, "Binary Trees & Graphs", "BFS/DFS traversal practice"));
        sessionRequestRepository.save(new SessionRequest(studentC, rahulPendingSlot, "Dynamic Programming", "Knapsack intuition"));

        SessionRequest confirmedReq = new SessionRequest(studentA, rahulConfirmedSlot, "Java Streams & Lambdas", "Master functional pipelines");
        confirmedReq.setStatus(SessionStatus.CONFIRMED);
        sessionRequestRepository.save(confirmedReq);

        SessionRequest completedReq = new SessionRequest(studentA, rahulPastSlot, "OOP & Collections", "Review HashMap internals");
        completedReq.setStatus(SessionStatus.COMPLETED);
        sessionRequestRepository.save(completedReq);

        SessionRequest declinedReq = new SessionRequest(studentC, priyaDeclinedSlot, "Neural Networks", "Intro to backpropagation");
        declinedReq.setStatus(SessionStatus.DECLINED);
        sessionRequestRepository.save(declinedReq);

        SessionRequest cancelledReq = new SessionRequest(studentB, arjunCancelledSlot, "SQL Indexing", "B-Tree index tuning");
        cancelledReq.setStatus(SessionStatus.CANCELLED);
        sessionRequestRepository.save(cancelledReq);

        // Keep open slots referenced clearly
        log.info("Seeded sample tutors, learners, {} time slots, and sample session requests.",
                rahulOpenSlot != null && priyaOpenSlot != null && arjunOpenSlot != null ? 8 : 0);

        // Sample notifications
        notificationRepository.save(new Notification(
                studentA,
                "Your tutoring request for 'Java Streams & Lambdas' with Rahul has been accepted."
        ));
        notificationRepository.save(new Notification(
                studentC,
                "Your tutoring request for 'Neural Networks' with Priya has been declined."
        ));
    }

    private Subject requireSubject(String name) {
        return subjectRepository.findByNameIgnoreCase(name)
                .orElseThrow(() -> new IllegalStateException("Expected default subject missing: " + name));
    }

    private TutorProfile createProfile(User user, String bio, Set<Subject> subjects) {
        TutorProfile profile = new TutorProfile(user, bio);
        profile.replaceSubjects(subjects);
        return tutorProfileRepository.save(profile);
    }
}
