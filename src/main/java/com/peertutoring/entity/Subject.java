package com.peertutoring.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.Locale;
import java.util.Objects;

/**
 * Represents an academic subject that tutors can teach on the platform.
 */
@Entity
@Table(
        name = "subjects",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_subjects_name", columnNames = "name")
        }
)
public class Subject {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    protected Subject() {
        // Required by JPA
    }

    public Subject(String name, String description) {
        this.name = name != null ? name.trim() : null;
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name != null ? name.trim() : null;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Subject other)) {
            return false;
        }
        String thisName = name == null ? null : name.toLowerCase(Locale.ROOT);
        String otherName = other.name == null ? null : other.name.toLowerCase(Locale.ROOT);
        return Objects.equals(thisName, otherName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name == null ? null : name.toLowerCase(Locale.ROOT));
    }
}
