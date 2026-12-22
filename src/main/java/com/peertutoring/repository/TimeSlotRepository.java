package com.peertutoring.repository;

import com.peertutoring.entity.TimeSlot;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for {@link TimeSlot} queries, overlap checks, and locking.
 */
public interface TimeSlotRepository extends JpaRepository<TimeSlot, Long> {

    @Query("""
            SELECT COUNT(ts) > 0 FROM TimeSlot ts
            WHERE ts.tutorProfile.id = :tutorProfileId
              AND ts.archived = false
              AND ts.startTime < :endTime
              AND ts.endTime > :startTime
            """)
    boolean existsOverlappingSlot(
            @Param("tutorProfileId") Long tutorProfileId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime
    );

    @Query("""
            SELECT COUNT(ts) > 0 FROM TimeSlot ts
            WHERE ts.tutorProfile.id = :tutorProfileId
              AND ts.id <> :excludeSlotId
              AND ts.archived = false
              AND ts.startTime < :endTime
              AND ts.endTime > :startTime
            """)
    boolean existsOverlappingSlotExcludingSelf(
            @Param("tutorProfileId") Long tutorProfileId,
            @Param("excludeSlotId") Long excludeSlotId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime
    );

    @EntityGraph(attributePaths = {"tutorProfile", "tutorProfile.user"})
    List<TimeSlot> findByTutorProfileIdAndArchivedFalseOrderByStartTimeAsc(Long tutorProfileId);

    @EntityGraph(attributePaths = {"tutorProfile", "tutorProfile.user"})
    List<TimeSlot> findByTutorProfileIdAndArchivedFalseAndAvailableTrueAndStartTimeAfterOrderByStartTimeAsc(
            Long tutorProfileId,
            Instant now
    );

    @EntityGraph(attributePaths = {"tutorProfile", "tutorProfile.user"})
    @Query("""
            SELECT ts FROM TimeSlot ts
            WHERE ts.archived = false
              AND ts.available = true
              AND ts.startTime > :now
            ORDER BY ts.startTime ASC
            """)
    Page<TimeSlot> findAvailableFutureSlots(@Param("now") Instant now, Pageable pageable);

    @EntityGraph(attributePaths = {"tutorProfile", "tutorProfile.user"})
    @Query("""
            SELECT ts FROM TimeSlot ts
            WHERE ts.archived = false
              AND ts.available = true
              AND ts.startTime > :now
              AND EXISTS (
                  SELECT s FROM ts.tutorProfile.subjects s
                  WHERE LOWER(s.name) LIKE LOWER(CONCAT('%', :subjectName, '%'))
              )
            ORDER BY ts.startTime ASC
            """)
    Page<TimeSlot> findAvailableFutureSlotsBySubject(
            @Param("now") Instant now,
            @Param("subjectName") String subjectName,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"tutorProfile", "tutorProfile.user"})
    Optional<TimeSlot> findWithTutorById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ts FROM TimeSlot ts WHERE ts.id = :id")
    Optional<TimeSlot> findByIdForUpdate(@Param("id") Long id);
}
