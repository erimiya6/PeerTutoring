package com.peertutoring;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;
import java.util.TimeZone;

/**
 * Entry point for the Peer Tutoring Exchange Spring Boot application.
 */
@SpringBootApplication
public class PeerTutoringApplication {

    public static void main(String[] args) {
        SpringApplication.run(PeerTutoringApplication.class, args);
    }

    /**
     * Ensures the JVM operates in UTC so all Instant/timestamp conversions are consistent.
     */
    @PostConstruct
    public void initUtcTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    /**
     * Provides an injectable UTC clock so time-based validations are deterministic and testable.
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
