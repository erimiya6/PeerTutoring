package com.peertutoring.repository;

import com.peertutoring.entity.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for {@link Subject} entities.
 */
public interface SubjectRepository extends JpaRepository<Subject, Long> {

    List<Subject> findAllByOrderByNameAsc();

    Optional<Subject> findByNameIgnoreCase(String name);
}
