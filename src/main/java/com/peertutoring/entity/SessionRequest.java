package com.peertutoring.entity;

import com.peertutoring.enums.SessionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Represents a learner's booking request and lifecycle record for a {@link TimeSlot}.
 */
@Entity
@Table(
        name = "session_requests",
        indexes = {
                @Index(name = "idx_session_requests_learner_status", columnList = "learner_id, status"),
                @Index(name = "idx_session_requests_slot_status", columnList = "slot_id, status")
        }
)
public class SessionRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "learner_id", nullable = false)
    private User learner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "slot_id", nullable = false)
    private TimeSlot timeSlot;

    @Column(nullable = false, length = 200)
    private String topic;

    @Column(name = "learning_goal", length = 500)
    private String learningGoal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SessionStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SessionRequest() {
        // Required by JPA
    }

    public SessionRequest(User learner, TimeSlot timeSlot, String topic, String learningGoal) {
        this.learner = learner;
        this.timeSlot = timeSlot;
        this.topic = topic;
        this.learningGoal = learningGoal;
        this.status = SessionStatus.PENDING;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public User getLearner() {
        return learner;
    }

    public TimeSlot getTimeSlot() {
        return timeSlot;
    }

    public String getTopic() {
        return topic;
    }

    public String getLearningGoal() {
        return learningGoal;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public void setStatus(SessionStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
