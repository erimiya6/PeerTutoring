package com.peertutoring.config;

import com.peertutoring.entity.Subject;
import com.peertutoring.repository.SubjectRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Ensures core academic subjects exist in the database on startup without duplicating existing rows.
 */
@Component
@Order(1)
public class SubjectDataInitializer implements CommandLineRunner {

    private static final List<SubjectSeed> DEFAULT_SUBJECTS = List.of(
            new SubjectSeed("Java Programming", "Core Java, OOP, collections, concurrency, and Spring Boot basics"),
            new SubjectSeed("Python", "Python fundamentals, scripting, OOP, and standard library"),
            new SubjectSeed("Data Structures and Algorithms", "Arrays, trees, graphs, dynamic programming, and complexity analysis"),
            new SubjectSeed("Database Management Systems", "SQL, relational modeling, normalization, transactions, and indexing"),
            new SubjectSeed("Mathematics", "Discrete math, linear algebra, calculus, and probability"),
            new SubjectSeed("Computer Networks", "OSI/TCP-IP layers, routing, HTTP, and socket fundamentals"),
            new SubjectSeed("Machine Learning", "Supervised/unsupervised learning, evaluation metrics, and scikit-learn")
    );

    private final SubjectRepository subjectRepository;

    public SubjectDataInitializer(SubjectRepository subjectRepository) {
        this.subjectRepository = subjectRepository;
    }

    @Override
    public void run(String... args) {
        for (SubjectSeed seed : DEFAULT_SUBJECTS) {
            subjectRepository.findByNameIgnoreCase(seed.name())
                    .orElseGet(() -> subjectRepository.save(new Subject(seed.name(), seed.description())));
        }
    }

    private record SubjectSeed(String name, String description) {
    }
}
