package com.peertutoring.repository;

import com.peertutoring.entity.TutorProfile;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * Spring Data JPA repository for {@link TutorProfile} lookup and subject-based discovery.
 */
public interface TutorProfileRepository extends JpaRepository<TutorProfile, Long> {

    boolean existsByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tp FROM TutorProfile tp WHERE tp.user.id = :userId")
    Optional<TutorProfile> findByUserIdForUpdate(@Param("userId") Long userId);

    @EntityGraph(attributePaths = {"user", "subjects"})
    Optional<TutorProfile> findWithDetailsByUserId(Long userId);

    @EntityGraph(attributePaths = {"user", "subjects"})
    Optional<TutorProfile> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"user"})
    @Query("SELECT tp FROM TutorProfile tp")
    Page<TutorProfile> findAllProfiles(Pageable pageable);

    @EntityGraph(attributePaths = {"user"})
    @Query("""
            SELECT tp FROM TutorProfile tp
            WHERE EXISTS (
                SELECT s FROM tp.subjects s
                WHERE s.id = :subjectId
            )
            """)
    Page<TutorProfile> findBySubjectId(@Param("subjectId") Long subjectId, Pageable pageable);

    @EntityGraph(attributePaths = {"user"})
    @Query("""
            SELECT tp FROM TutorProfile tp
            WHERE EXISTS (
                SELECT s FROM tp.subjects s
                WHERE LOWER(s.name) LIKE LOWER(CONCAT('%', :subjectName, '%'))
            )
            """)
    Page<TutorProfile> findBySubjectNameContaining(@Param("subjectName") String subjectName, Pageable pageable);
}
