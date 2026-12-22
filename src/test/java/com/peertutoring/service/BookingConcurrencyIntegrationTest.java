package com.peertutoring.service;

import com.peertutoring.dto.request.CreateSessionRequest;
import com.peertutoring.entity.SessionRequest;
import com.peertutoring.entity.TimeSlot;
import com.peertutoring.entity.TutorProfile;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.enums.SessionStatus;
import com.peertutoring.exception.ConflictException;
import com.peertutoring.repository.NotificationRepository;
import com.peertutoring.repository.SessionRequestRepository;
import com.peertutoring.repository.TimeSlotRepository;
import com.peertutoring.repository.TutorProfileRepository;
import com.peertutoring.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies database-level pessimistic locking prevents double bookings and
 * overlapping learner sessions under true concurrent threads against PostgreSQL.
 */
@SpringBootTest
@ActiveProfiles("test")
class BookingConcurrencyIntegrationTest {

    @Autowired
    private SessionRequestService sessionRequestService;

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

    @BeforeEach
    void setUp() {
        cleanAll();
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
    void concurrentAcceptOnSameSlotAllowsExactlyOneBooking() throws Exception {
        User tutor = userRepository.save(new User("Rahul", "rahul@example.com", "hashed", Role.TUTOR));
        TutorProfile profile = tutorProfileRepository.save(new TutorProfile(tutor, "Java & DSA tutor"));
        User studentA = userRepository.save(new User("Student A", "studenta@example.com", "hashed", Role.LEARNER));
        User studentB = userRepository.save(new User("Student B", "studentb@example.com", "hashed", Role.LEARNER));

        Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant end = start.plus(1, ChronoUnit.HOURS);
        TimeSlot slot = timeSlotRepository.save(new TimeSlot(profile, start, end));

        SessionRequest reqA = sessionRequestRepository.save(new SessionRequest(studentA, slot, "Java", "Goal A"));
        SessionRequest reqB = sessionRequestRepository.save(new SessionRequest(studentB, slot, "DSA", "Goal B"));

        List<Outcome> outcomes = runConcurrently(
                () -> sessionRequestService.acceptRequest(tutor.getId(), reqA.getId()),
                () -> sessionRequestService.acceptRequest(tutor.getId(), reqB.getId())
        );

        long successes = outcomes.stream().filter(Outcome::succeeded).count();
        long conflicts = outcomes.stream().filter(o -> o.error() instanceof ConflictException).count();

        assertThat(successes).isEqualTo(1);
        assertThat(conflicts).isEqualTo(1);

        TimeSlot reloadedSlot = timeSlotRepository.findById(slot.getId()).orElseThrow();
        assertThat(reloadedSlot.isAvailable()).isFalse();

        List<SessionRequest> allRequests = sessionRequestRepository.findAll();
        assertThat(allRequests.stream().filter(r -> r.getStatus() == SessionStatus.CONFIRMED).count()).isEqualTo(1);
        assertThat(allRequests.stream().filter(r -> r.getStatus() == SessionStatus.PENDING).count()).isEqualTo(1);
    }

    @Test
    void concurrentAcceptForSameLearnerOverlappingSlotsAllowsExactlyOneBooking() throws Exception {
        User tutor1 = userRepository.save(new User("Rahul", "rahul@example.com", "hashed", Role.TUTOR));
        TutorProfile profile1 = tutorProfileRepository.save(new TutorProfile(tutor1, "Java tutor"));

        User tutor2 = userRepository.save(new User("Priya", "priya@example.com", "hashed", Role.TUTOR));
        TutorProfile profile2 = tutorProfileRepository.save(new TutorProfile(tutor2, "Python tutor"));

        User studentA = userRepository.save(new User("Student A", "studenta@example.com", "hashed", Role.LEARNER));

        Instant base = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        TimeSlot slot1 = timeSlotRepository.save(new TimeSlot(profile1, base, base.plus(1, ChronoUnit.HOURS)));
        TimeSlot slot2 = timeSlotRepository.save(
                new TimeSlot(profile2, base.plus(30, ChronoUnit.MINUTES), base.plus(90, ChronoUnit.MINUTES))
        );

        SessionRequest req1 = sessionRequestRepository.save(new SessionRequest(studentA, slot1, "Java", "Goal 1"));
        SessionRequest req2 = sessionRequestRepository.save(new SessionRequest(studentA, slot2, "Python", "Goal 2"));

        List<Outcome> outcomes = runConcurrently(
                () -> sessionRequestService.acceptRequest(tutor1.getId(), req1.getId()),
                () -> sessionRequestService.acceptRequest(tutor2.getId(), req2.getId())
        );

        long successes = outcomes.stream().filter(Outcome::succeeded).count();
        long conflicts = outcomes.stream().filter(o -> o.error() instanceof ConflictException).count();

        assertThat(successes).isEqualTo(1);
        assertThat(conflicts).isEqualTo(1);

        List<SessionRequest> learnerRequests = sessionRequestRepository.findByLearnerIdOrderByCreatedAtDesc(studentA.getId());
        assertThat(learnerRequests.stream().filter(r -> r.getStatus() == SessionStatus.CONFIRMED).count()).isEqualTo(1);
    }

    @Test
    void concurrentDuplicateCreateRequestBySameLearnerAllowsExactlyOnePending() throws Exception {
        User tutor = userRepository.save(new User("Rahul", "rahul@example.com", "hashed", Role.TUTOR));
        TutorProfile profile = tutorProfileRepository.save(new TutorProfile(tutor, "Java & DSA tutor"));
        User studentA = userRepository.save(new User("Student A", "studenta@example.com", "hashed", Role.LEARNER));

        Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        TimeSlot slot = timeSlotRepository.save(new TimeSlot(profile, start, start.plus(1, ChronoUnit.HOURS)));

        List<Outcome> outcomes = runConcurrently(
                () -> sessionRequestService.createRequest(
                        studentA.getId(),
                        slot.getId(),
                        new CreateSessionRequest("Java Streams", "Attempt 1")
                ),
                () -> sessionRequestService.createRequest(
                        studentA.getId(),
                        slot.getId(),
                        new CreateSessionRequest("Java Streams", "Attempt 2")
                )
        );

        long successes = outcomes.stream().filter(Outcome::succeeded).count();
        long conflicts = outcomes.stream().filter(o -> o.error() instanceof ConflictException).count();

        assertThat(successes).isEqualTo(1);
        assertThat(conflicts).isEqualTo(1);

        List<SessionRequest> requests = sessionRequestRepository.findByLearnerIdOrderByCreatedAtDesc(studentA.getId());
        assertThat(requests).hasSize(1);
        assertThat(requests.get(0).getStatus()).isEqualTo(SessionStatus.PENDING);
    }

    private List<Outcome> runConcurrently(Callable<Object> task1, Callable<Object> task2) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Callable<Outcome> wrap1 = () -> executeAtGate(ready, startGate, task1);
            Callable<Outcome> wrap2 = () -> executeAtGate(ready, startGate, task2);

            Future<Outcome> future1 = executor.submit(wrap1);
            Future<Outcome> future2 = executor.submit(wrap2);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            startGate.countDown();

            return List.of(
                    future1.get(10, TimeUnit.SECONDS),
                    future2.get(10, TimeUnit.SECONDS)
            );
        } finally {
            executor.shutdownNow();
        }
    }

    private Outcome executeAtGate(CountDownLatch ready, CountDownLatch startGate, Callable<Object> task) {
        try {
            ready.countDown();
            startGate.await(5, TimeUnit.SECONDS);
            task.call();
            return new Outcome(true, null);
        } catch (Throwable t) {
            return new Outcome(false, t);
        }
    }

    private record Outcome(boolean succeeded, Throwable error) {
    }
}
