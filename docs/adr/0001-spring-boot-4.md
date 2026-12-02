# ADR 0001: Spring Boot 4.x instead of 3.x

- Status: accepted
- Date: 2026-12-03

## Context

The build brief names "Spring Boot 3.x". The first OWASP dependency-check run (CVSS ≥ 7 fails the build)
flagged the Boot 3.5 dependency tree:

| Dependency (Boot 3.5.16 managed) | Findings | Highest CVSS |
|---|---|---|
| spring-core 6.2.19 | 12 | 9.8 |
| tomcat-embed-core 10.1.55 | 14 | 9.8 |
| postgresql 42.7.11 | 1 | 8.2 |
| httpcore5 5.0.2 (test scope, via Testcontainers 1.x docker-java) | several | ≥ 7 |

Suppressing these would make the security gate meaningless; overriding single versions inside a Boot 3
line mixes Framework 6 with Framework 7 artifacts.

## Decision

Move the whole build to **Spring Boot 4.2.0** (Spring Framework 7.1, Tomcat 11, Jackson 3, Testcontainers 2,
Flyway 12, PostgreSQL JDBC 42.7.14). Java stays at 21.

Code changes this forced:

- Jackson 3 (`tools.jackson.*`) for the canonical idempotency fingerprint and the contracts module;
  ArchUnit's framework-free-domain rule now also bans `tools.jackson..`.
- json-schema-validator 3.x API (`SchemaRegistry`, `SpecificationVersion.DRAFT_2020_12`).
- Modular starters (`spring-boot-starter-webmvc`, `spring-boot-starter-flyway`) and test slices in their
  new packages (`webmvc.test.autoconfigure`, `jdbc.test.autoconfigure`).
- `TestRestTemplate` (deprecated for removal) replaced by `RestTestClient`.
- `@AutoConfigureMetrics` replaces `@AutoConfigureObservability` in tests.
- JSpecify `@Nullable` replaces `org.springframework.lang.Nullable`.

## Consequences

- Deviation from the brief's "3.x", made with the owner's explicit approval ("Boot 4.x'e geç").
- All guarantees from Phases 0 and 1 are re-proven by the same test suite on the new stack.
- Later phases must use Boot 4 idioms (Jackson 3, modular starters); Spring Kafka, Spring Batch and
  Spring Security versions come from the Boot 4.2 BOM.
