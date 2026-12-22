# Peer Tutoring Exchange

A backend **Spring Boot 3 + PostgreSQL + Spring Security + JWT** REST API that connects students who need academic assistance (**Learners**) with students willing to teach (**Tutors**). Built as a clean, well-documented, viva-ready final-year academic project.

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Technology Stack](#2-technology-stack)
3. [Application Architecture](#3-application-architecture)
4. [Database Design & ER Diagram](#4-database-design--er-diagram)
5. [Core Business Rules & Concurrency Safety](#5-core-business-rules--concurrency-safety)
6. [REST API Reference](#6-rest-api-reference)
7. [Sample Data](#7-sample-data)
8. [Setup & Running Instructions](#8-setup--running-instructions)
9. [Testing & Verification](#9-testing--verification)
10. [Postman Demonstration Guide](#10-postman-demonstration-guide)
11. [Viva Quick Reference](#11-viva-quick-reference)

---

## 1. Project Overview

### Tutors can:
- Register and log in securely with JWT authentication.
- Create and update their tutor teaching profile (`bio`).
- Assign and update subjects they teach (`Java Programming`, `Python`, `Data Structures and Algorithms`, etc.).
- Publish future availability time slots (with automatic overlap prevention).
- View incoming session requests and **Accept** or **Decline** them.
- Mark confirmed sessions as **Completed** only after the session has ended (`endTime` has passed), cancel upcoming sessions, and view session history.

### Learners can:
- Register and log in securely with JWT authentication.
- Browse tutors, filter/search tutors by subject, and inspect tutor profiles.
- View available future time slots across tutors or for a specific tutor.
- Submit tutoring session requests (`PENDING`) with a topic and learning goal.
- Cancel confirmed sessions before their scheduled start time (releasing the slot back to availability).
- View session history and manage private in-app notifications.

---

## 2. Technology Stack

| Category | Technology |
| :--- | :--- |
| Language & Runtime | Java 21 |
| Framework | Spring Boot 3.5.0 (Spring Web, Spring Data JPA, Spring Security, Bean Validation) |
| ORM & Database | Hibernate ORM 6.6 + PostgreSQL 16 / 18 |
| Authentication | Stateless JWT (`io.jsonwebtoken:jjwt` 0.12.6) + BCrypt password hashing |
| API Documentation | OpenAPI 3 / Swagger UI (`springdoc-openapi-starter-webmvc-ui` 2.8.8) |
| Testing | JUnit 5, Mockito, Spring Boot Test (`MockMvc`), multi-threaded PostgreSQL concurrency tests |
| Packaging & CI | Maven, Docker (multi-stage), Docker Compose, GitHub Actions |

---

## 3. Application Architecture

The backend uses a **clean layered architecture** with constructor-based dependency injection and strict separation of concerns:

```mermaid
flowchart LR
    Client["Client (Postman / Swagger UI)"]
    Filter["Security Layer (JwtAuthenticationFilter + SecurityConfig)"]
    Ctrl["Controller Layer (@RestController + @Valid DTOs)"]
    Svc["Service Layer (@Service + @Transactional + Rules)"]
    Repo["Repository Layer (Spring Data JPA + PESSIMISTIC_WRITE)"]
    DB[("PostgreSQL (UTC Timestamps)")]
    Advice["Exception Layer (@RestControllerAdvice)"]

    Client --> Filter --> Ctrl --> Svc --> Repo --> DB
    Ctrl -.->|Validation / Auth Errors| Advice
    Svc -.->|403 / 404 / 409 Exceptions| Advice
    Advice -.->|Standard ApiErrorResponse JSON| Client
```

### Package Layout
```text
src/main/java/com/peertutoring/
├── PeerTutoringApplication.java      # Main entry point + UTC timezone setup
├── config/                           # SecurityConfig, OpenApiConfig, seeders
├── controller/                       # REST controllers (no business logic)
├── dto/
│   ├── request/                      # Validated Java records for inputs
│   └── response/                     # Safe API projections (never expose JPA entities)
├── entity/                           # JPA entities mapped to PostgreSQL tables
├── enums/                            # Role, SessionStatus (with transition rules)
├── exception/                        # Custom exceptions + GlobalExceptionHandler
├── repository/                       # Spring Data JPA + PESSIMISTIC_WRITE queries
├── security/                         # JwtService, JwtAuthenticationFilter, UserDetails
├── service/                          # Service interfaces and @Transactional implementations
│   └── impl/
└── util/                             # Shared helpers (SortUtils allowlist validation)
```

---

## 4. Database Design & ER Diagram

All timestamps are stored and serialized in **UTC** (`Instant` + `hibernate.jdbc.time_zone: UTC`).

```mermaid
erDiagram
    users ||--o| tutor_profiles : "has optional (1:1)"
    tutor_profiles }o--o{ subjects : "teaches (M:N via tutor_subjects)"
    tutor_profiles ||--o{ time_slots : "publishes (1:N)"
    users ||--o{ session_requests : "submits as learner (1:N)"
    time_slots ||--o{ session_requests : "receives (1:N)"
    users ||--o{ notifications : "receives (1:N)"

    users {
        bigint id PK
        varchar name
        varchar email UK
        varchar password_hash
        varchar role
        timestamptz created_at
        timestamptz updated_at
    }

    tutor_profiles {
        bigint id PK
        bigint user_id FK,UK
        varchar bio
        timestamptz created_at
        timestamptz updated_at
    }

    subjects {
        bigint id PK
        varchar name UK
        varchar description
    }

    tutor_subjects {
        bigint tutor_profile_id PK,FK
        bigint subject_id PK,FK
    }

    time_slots {
        bigint id PK
        bigint tutor_profile_id FK
        timestamptz start_time
        timestamptz end_time
        boolean is_available
        boolean is_archived
        timestamptz created_at
    }

    session_requests {
        bigint id PK
        bigint learner_id FK
        bigint slot_id FK
        varchar topic
        varchar learning_goal
        varchar status
        timestamptz created_at
        timestamptz updated_at
    }

    notifications {
        bigint id PK
        bigint user_id FK
        varchar message
        boolean is_read
        timestamptz created_at
    }
```

### Relationship Explanations
1. **`users` ↔ `tutor_profiles` (1:1):** Shared authentication table `users` holds both tutors and learners; only tutors create a `tutor_profiles` row (`UNIQUE(user_id)` guarantees one profile per tutor).
2. **`tutor_profiles` ↔ `subjects` (M:N via `tutor_subjects`):** A tutor teaches multiple subjects and a subject can have multiple tutors; composite PK `(tutor_profile_id, subject_id)` prevents duplicate assignments.
3. **`tutor_profiles` → `time_slots` (1:N):** Each availability window belongs to one tutor. Slots with historical requests are soft-archived (`is_archived = true`) instead of deleted so history stays intact.
4. **`users` (Learner) → `session_requests` (1:N):** Tracks all requests and past/upcoming sessions for a learner.
5. **`time_slots` → `session_requests` (1:N):** Multiple learners can hold `PENDING` requests on an open slot, while at most one request per slot may transition to `CONFIRMED`.
6. **`users` → `notifications` (1:N):** Private per-user alerts triggered when requests are accepted or declined.

---

## 5. Core Business Rules & Concurrency Safety

1. **Interval Overlap Prevention:** For a given tutor, two slots overlap iff `existing.startTime < new.endTime AND existing.endTime > new.startTime`. Adjacent slots (`10:00–11:00` and `11:00–12:00`) are allowed (`201 Created`); overlapping slots (`10:30–11:30`) return `409 Conflict`.
2. **State Machine (`SessionStatus`):**
   - `PENDING → CONFIRMED`, `DECLINED`, or `CANCELLED` (learner can cancel own pending request)
   - `CONFIRMED → CANCELLED` (either participant before start time, frees slot) or `COMPLETED` (tutor only, after session end time)
   - Invalid transitions return `409 Conflict`.
3. **Concurrency Protection (`PESSIMISTIC_WRITE`):**
   - Accepting a booking executes inside `@Transactional` and acquires PostgreSQL row locks (`SELECT ... FOR UPDATE`) in a strict global hierarchy: `User (learner) → TimeSlot → SessionRequest`.
   - This prevents **double bookings on the same slot** AND **overlapping confirmed sessions for the same learner across different tutors**, while avoiding deadlocks. Competing requests receive `409 Conflict`.

---

## 6. REST API Reference

Interactive Swagger UI is available once running at: `http://localhost:8080/swagger-ui.html` (OpenAPI spec at `/v3/api-docs`).

### Authentication
| Method | Endpoint | Auth | Role | Success | Error Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | Any | `201 Created` (`AuthResponse`) | `400`, `409` (duplicate email) |
| `POST` | `/api/auth/login` | Public | Any | `200 OK` (`AuthResponse`) | `400`, `401` (bad credentials) |
| `GET` | `/api/auth/me` | JWT | Any | `200 OK` (`UserResponse`) | `401` |

### Tutor Profiles & Subjects
| Method | Endpoint | Auth | Role | Success | Error Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/tutors/profile` | JWT | `TUTOR` | `201 Created` | `400`, `401`, `403`, `404`, `409` |
| `PUT` | `/api/tutors/profile` | JWT | `TUTOR` | `200 OK` | `400`, `401`, `403`, `404` |
| `GET` | `/api/tutors/me/profile` | JWT | `TUTOR` | `200 OK` | `401`, `403`, `404` |
| `PUT` | `/api/tutors/me/subjects` | JWT | `TUTOR` | `200 OK` | `400`, `401`, `403`, `404` |
| `GET` | `/api/tutors?subject=&subjectId=&availableOnly=false&page=0&size=10` | JWT | Any | `200 OK` (`PagedResponse`) | `400` (bad sort), `401` |
| `GET` | `/api/tutors/{id}` | JWT | Any | `200 OK` | `401`, `404` |
| `GET` | `/api/tutors/{id}/subjects` | JWT | Any | `200 OK` | `401`, `404` |
| `GET` | `/api/subjects` | JWT | Any | `200 OK` | `401` |

### Time Slots
| Method | Endpoint | Auth | Role | Success | Error Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/tutors/me/slots` | JWT | `TUTOR` | `201 Created` | `400` (past/invalid range), `401`, `403`, `404`, `409` (overlap) |
| `PUT` | `/api/tutors/me/slots/{slotId}` | JWT | `TUTOR` (owner) | `200 OK` | `400` (past/invalid range), `401`, `403`, `404`, `409` (overlap/active requests) |
| `GET` | `/api/tutors/me/slots` | JWT | `TUTOR` | `200 OK` | `401`, `403`, `404` |
| `GET` | `/api/tutors/{id}/slots` | JWT | Any | `200 OK` | `401`, `404` |
| `GET` | `/api/slots/available?subject=&page=0&size=10` | JWT | Any | `200 OK` (`PagedResponse`) | `401` |
| `DELETE` | `/api/tutors/me/slots/{slotId}` | JWT | `TUTOR` (owner) | `204 No Content` | `401`, `403`, `404`, `409` (confirmed session) |

### Session Requests, History & Notifications
| Method | Endpoint | Auth | Role / Ownership | Success | Error Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/slots/{slotId}/requests` | JWT | `LEARNER` | `201 Created` | `400`, `401`, `403`, `404`, `409` |
| `GET` | `/api/learners/me/requests?status=` | JWT | `LEARNER` | `200 OK` | `401`, `403` |
| `GET` | `/api/tutors/me/requests?status=` | JWT | `TUTOR` | `200 OK` | `401`, `403` |
| `GET` | `/api/requests/{id}` | JWT | Participant only | `200 OK` | `401`, `403`, `404` |
| `PATCH` | `/api/requests/{id}/accept` | JWT | `TUTOR` (slot owner) | `200 OK` | `401`, `403`, `404`, `409` |
| `PATCH` | `/api/requests/{id}/decline` | JWT | `TUTOR` (slot owner) | `200 OK` | `401`, `403`, `404`, `409` |
| `PATCH` | `/api/requests/{id}/cancel` | JWT | Learner (if pending) or participant (before start) | `200 OK` | `401`, `403`, `404`, `409` |
| `PATCH` | `/api/requests/{id}/complete` | JWT | `TUTOR` (owner, after end time) | `200 OK` | `401`, `403`, `404`, `409` |
| `GET` | `/api/learners/me/sessions?status=` | JWT | `LEARNER` | `200 OK` | `401`, `403` |
| `GET` | `/api/tutors/me/sessions?status=` | JWT | `TUTOR` | `200 OK` | `401`, `403` |
| `GET` | `/api/notifications` | JWT | Owner | `200 OK` | `401` |
| `GET` | `/api/notifications/unread` | JWT | Owner | `200 OK` | `401` |
| `PATCH` | `/api/notifications/{id}/read` | JWT | Owner | `200 OK` | `401`, `403`, `404` |

### Standard Error Response Format
```json
{
  "timestamp": "2026-12-20T10:00:00Z",
  "status": 409,
  "error": "Conflict",
  "message": "This time slot has already been booked.",
  "validationErrors": null
}
```

---

## 7. Sample Data

When running outside the `test` profile with an empty database (`SEED_ENABLED=true`), `SubjectDataInitializer` and `SampleDataSeeder` automatically populate:

| Role | Name | Email | Subjects / Activity |
| :--- | :--- | :--- | :--- |
| `TUTOR` | Rahul | `rahul@peertutoring.dev` | Java Programming, DSA (open, pending, confirmed, completed slots) |
| `TUTOR` | Priya | `priya@peertutoring.dev` | Python, Machine Learning (open + declined request) |
| `TUTOR` | Arjun | `arjun@peertutoring.dev` | DBMS, Computer Networks (open + cancelled session) |
| `LEARNER` | Student A | `student.a@peertutoring.dev` | Confirmed + completed sessions + acceptance notification |
| `LEARNER` | Student B | `student.b@peertutoring.dev` | Pending + cancelled requests |
| `LEARNER` | Student C | `student.c@peertutoring.dev` | Pending + declined requests + decline notification |

Demo password is configured via `DEMO_USER_PASSWORD` (default local demo value in `.env.example` / `application.yml`; override in non-local environments).

---

## 8. Setup & Running Instructions

### Option A: Run Locally with PostgreSQL & Maven
1. **Clone the repository:**
   ```bash
   git clone https://github.com/erimiya6/PeerTutoring.git
   cd PeerTutoring
   ```
2. **Create PostgreSQL databases:**
   ```bash
   createdb peertutoring
   createdb peertutoring_test
   ```
3. **Configure environment variables (optional):**
   ```bash
   cp .env.example .env
   # Update DB_USERNAME / DB_PASSWORD / JWT_SECRET if needed
   ```
4. **Load `.env` and run the application:**
   (`mvn spring-boot:run` does not read `.env` automatically, so load it into your shell first if you created `.env`.)

   **macOS / Linux (bash/zsh):**
   ```bash
   set -a; source .env; set +a
   mvn spring-boot:run
   ```

   **Windows (PowerShell):**
   ```powershell
   Get-Content .env | Where-Object { $_ -and -not $_.StartsWith('#') } | ForEach-Object {
     $k, $v = $_ -split '=', 2
     [System.Environment]::SetEnvironmentVariable($k.Trim(), $v.Trim(), 'Process')
   }
   mvn spring-boot:run
   ```
5. Verify at `http://localhost:8080/api/health` and Swagger UI at `http://localhost:8080/swagger-ui.html`.

### Option B: Run with Docker Compose
```bash
docker compose up --build
```
This starts PostgreSQL 16 (`peertutoring`) and the Spring Boot API on port `8080`.

---

## 9. Testing & Verification

Run all unit, integration, and real PostgreSQL concurrency tests:
```bash
mvn test
```

### Verified Test Suite Summary (49 Tests)
- `PeerTutoringApplicationTests` (2 tests): Context bootstrap, `/api/health`, and `/v3/api-docs` OpenAPI availability.
- `AuthServiceImplTest` (4 unit tests) & `AuthIntegrationTest` (7 integration tests): Registration, BCrypt hashing, password complexity, duplicate `409`, login, wrong password `401`, validation `400`, missing/invalid JWT `401`, `405` method handling.
- `TutorProfileServiceImplTest` (4 unit tests), `SubjectServiceImplTest` (2 unit tests), & `TutorProfileAndSubjectIntegrationTest` (4 integration tests): Create/update profile, subject deduplication, learner `403`, cross-tutor isolation, subject + `availableOnly` search, sort field allowlist validation (`400`).
- `TimeSlotServiceImplTest` (8 unit tests) & `TimeSlotIntegrationTest` (3 integration tests): Future/range checks, overlap rejection `409`, adjacent intervals allowed `201`, slot editing (`PUT /api/tutors/me/slots/{slotId}`) ownership/overlap/active-request guards, cross-tutor delete `403`, archiving with pending request cleanup & notifications.
- `SessionRequestServiceImplTest` (7 unit tests), `NotificationServiceImplTest` (3 unit tests), & `SessionBookingIntegrationTest` (2 integration tests): Request lifecycle, `PENDING → CANCELLED` withdrawal, cross-tutor `403` rejection on pending `/accept` and `/decline`, accept/decline/cancel/complete transitions, post-session (`endTime`) completion check, notifications on accept/decline/cancel, slot re-availability, slot archival, history endpoints.
- `BookingConcurrencyIntegrationTest` (3 real multi-threaded PostgreSQL tests):
  1. Two learners competing for the same slot concurrently → exactly **1** `CONFIRMED`, **1** `ConflictException`.
  2. One learner with overlapping requests across two different tutors accepted concurrently → exactly **1** `CONFIRMED`, **1** `ConflictException`.
  3. Same learner submitting duplicate `createRequest` calls concurrently for one slot → exactly **1** `PENDING`, **1** `ConflictException`.

---

## 10. Postman Demonstration Guide

Import [PeerTutoringExchange.postman_collection.json](postman/PeerTutoringExchange.postman_collection.json) into Postman:
1. Run folder **`0. Health & Subjects`** to verify health and fetch subject IDs (`javaSubjectId`, `dsaSubjectId`).
2. Run folder **`1. Demo A - Normal End-to-End Workflow`** sequentially (registers fresh Tutor & Learner, creates profile, publishes slot, searches Java tutors with `availableOnly=true`, submits request, accepts, checks notification & marks read, cancels session, confirms slot is available again).
3. Run folder **`2. Demo B - Session Completion Flow`** sequentially: run `B1`–`B6` immediately (`start = now + 60s`, `end = now + 120s` UTC), **wait until `compSlotEnd` passes (~2 minutes)**, then run `B7`–`B9` to complete the session and verify `COMPLETED` in both participants' history.
4. Run folder **`3. Demo C - Failure & Security Cases`** to demonstrate `409 Conflict` (overlapping slot, invalid transition, pre-end completion), `403 Forbidden` (learner attempting tutor actions), and `401 Unauthorized` (unauthenticated call).
5. Run folder **`4. Demo D - Competing Requests & Cross-Tutor Failure Case`** to show two learners requesting one slot, a different tutor getting `403` on `/accept` and `/decline` for both requests, and the owning tutor getting `200` on one and `409` on the other (sequential in Postman; run `mvn test -Dtest=BookingConcurrencyIntegrationTest` for true multi-threaded concurrency).

---

## 11. Viva Quick Reference

- **IoC & DI:** Spring creates and injects beans (`@Service`, `@Repository`, `@RestController`) using constructor injection (`private final` fields).
- **Stateless Security:** `JwtAuthenticationFilter` validates Bearer JWTs once per request and populates `SecurityContextHolder`; `BCryptPasswordEncoder` salts and hashes passwords.
- **JPA Relationships:** `@OneToOne` (`User`–`TutorProfile`), `@ManyToMany` with `@JoinTable` (`TutorProfile`–`Subject`), `@ManyToOne` (`TimeSlot`, `SessionRequest`, `Notification`), using `FetchType.LAZY` + `@EntityGraph` to avoid N+1 queries.
- **ACID & Concurrency:** `@Transactional` wraps booking updates and notifications atomically; `LockModeType.PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) serializes concurrent booking attempts safely in PostgreSQL.
