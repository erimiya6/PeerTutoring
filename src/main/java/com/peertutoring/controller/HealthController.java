package com.peertutoring.controller;

import jakarta.persistence.EntityManager;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * Lightweight health check endpoint used to verify web layer and PostgreSQL connectivity.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final EntityManager entityManager;

    public HealthController(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        Object result = entityManager.createNativeQuery("SELECT 1").getSingleResult();
        boolean dbUp = result != null && ((Number) result).intValue() == 1;
        return ResponseEntity.ok(Map.of(
                "status", dbUp ? "UP" : "DOWN",
                "database", dbUp ? "CONNECTED" : "DISCONNECTED",
                "timestamp", Instant.now()
        ));
    }
}
