package com.peertutoring.repository;

import com.peertutoring.entity.SessionRequest;
import com.peertutoring.enums.SessionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for {@link SessionRequest} booking, conflict checks, and history queries.
 */
public interface SessionRequestRepository extends JpaRepository<SessionRequest, Long> {

    interface LockTargets {
        Long getLearnerId();
        Long getTimeSlotId();
    }

    @Query("""
            SELECT sr.learner.id AS learnerId, sr.timeSlot.id AS timeSlotId
            FROM SessionRequest sr
            WHERE sr.id = :id
            """)
    Optional<LockTargets> findLockTargetsById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sr FROM SessionRequest sr WHERE sr.id = :id")
    Optional<SessionRequest> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"learner", "timeSlot", "timeSlot.tutorProfile", "timeSlot.tutorProfile.user"})
    Optional<SessionRequest> findWithDetailsById(Long id);

    boolean existsByTimeSlotId(Long timeSlotId);

    boolean existsByTimeSlotIdAndStatus(Long timeSlotId, SessionStatus status);

    boolean existsByTimeSlotIdAndStatusIn(Long timeSlotId, Collection<SessionStatus> statuses);

    @EntityGraph(attributePaths = {"learner"})
    List<SessionRequest> findByTimeSlotIdAndStatus(Long timeSlotId, SessionStatus status);

    boolean existsByLearnerIdAndTimeSlotIdAndStatusIn(
            Long learnerId,
            Long timeSlotId,
            Collection<SessionStatus> statuses
    );

    @Query("""
            SELECT COUNT(sr) > 0 FROM SessionRequest sr
            WHERE sr.learner.id = :learnerId
              AND sr.status = com.peertutoring.enums.SessionStatus.CONFIRMED
              AND sr.timeSlot.startTime < :endTime
              AND sr.timeSlot.endTime > :startTime
            """)
    boolean existsOverlappingConfirmedForLearner(
            @Param("learnerId") Long learnerId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime
    );

    @EntityGraph(attributePaths = {"learner", "timeSlot", "timeSlot.tutorProfile", "timeSlot.tutorProfile.user"})
    List<SessionRequest> findByLearnerIdOrderByCreatedAtDesc(Long learnerId);

    @EntityGraph(attributePaths = {"learner", "timeSlot", "timeSlot.tutorProfile", "timeSlot.tutorProfile.user"})
    List<SessionRequest> findByLearnerIdAndStatusOrderByCreatedAtDesc(Long learnerId, SessionStatus status);

    @EntityGraph(attributePaths = {"learner", "timeSlot", "timeSlot.tutorProfile", "timeSlot.tutorProfile.user"})
    List<SessionRequest> findByTimeSlotTutorProfileUserIdOrderByCreatedAtDesc(Long tutorUserId);

    @EntityGraph(attributePaths = {"learner", "timeSlot", "timeSlot.tutorProfile", "timeSlot.tutorProfile.user"})
    List<SessionRequest> findByTimeSlotTutorProfileUserIdAndStatusOrderByCreatedAtDesc(
            Long tutorUserId,
            SessionStatus status
    );
}
