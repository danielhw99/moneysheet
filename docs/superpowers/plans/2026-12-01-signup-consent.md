# Signup consent implementation plan

Goal: require explicit terms, privacy and age-14 self declaration for new signups.
Architecture: nullable legacy evidence in users; strict DTO/service validation before proof consumption; UTC server timestamps. No date of birth or retrospective consent.
Stack: Java 21, Spring Boot, JPA, MySQL, Flyway, JUnit/MockMvc/Testcontainers.

1. Add V14__signup_consent.sql and nullable User fields; entity regression tests. Commit schema only.
2. Extend SignupInput with termsVersion/termsAgreed/ageConfirmed. Both document versions are 2026-12-01. Reject omitted/null/false assertions and stale versions with VALIDATION field errors before consuming verificationToken. Record server timestamps in SignupService. Run unit/MVC tests and commit.
3. Extend isolated MySQL integration tests for persistence, rollback and V13 legacy preservation. Update Swagger and README with coordinated FE/BE deployment and migration requirements. Run focused integration tests and commit. Do not apply V14 to development/production, push BE or create BE PR.

Completed: all three implementation steps verified. Windows 269 tests and bootJar pass; isolated MySQL 30 unique tests verified (one V14 history expectation corrected and rerun successfully). Real databases unchanged; BE not pushed.
