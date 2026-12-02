# PayLab

**Marketplace payment orchestration and settlement engine**: the hard part of multi-seller payments in Türkiye.
One basket, many sellers: split payments, per-line refunds, installments (taksit), multi-acquirer routing,
simulated 3-D Secure, a double-entry ledger as the single source of truth, seller payouts, three-way
reconciliation and the chargeback lifecycle.

> Portfolio project, built in reviewed phases. Every claim in this README is backed by code, a test or a
> committed result file in this repository. Sections are added only when the phase that proves them lands.

## Status

| Phase | Scope | State |
|---|---|---|
| 0 | Repo skeleton, Maven modules, contracts module, compose, CI, ArchUnit baseline | ✅ done |
| 1 | payment-service core: basket, state machine, idempotency, Money + rounding | ✅ done (F2) |
| 2 | vault-service: envelope encryption, key rotation | next |
| 3–14 | acquirers + routing, outbox/Kafka, ledger, installments, payouts, chargebacks, reconciliation, webhooks, observability, k6 lab, console, docs | planned |

Stack: Java 21 · Spring Boot 4.2 (Framework 7.1, Jackson 3) · PostgreSQL 16 · Flyway · Kafka 4 · Testcontainers 2 ·
ArchUnit · JaCoCo · Prometheus / Grafana / Jaeger. Boot 4 instead of the briefed 3.x because the 3.5 tree failed
the CVE gate: see [ADR 0001](docs/adr/0001-spring-boot-4.md).

The approved programme plan (both this repo and the separate PayLab Ops Assistant) is in
[`docs/superpowers/specs/2026-12-02-paylab-program-plan.md`](docs/superpowers/specs/2026-12-02-paylab-program-plan.md).

## Architecture

```mermaid
flowchart LR
    client([Checkout client]) -->|REST| payment[payment-service]
    console([Admin console]) --> bff[admin-bff]
    payment -->|REST, vault-edge network| vault[vault-service]
    payment -->|REST| acq[acquirer-sim<br/>acq-a / acq-b]
    payment -. outbox .-> kafka[(Kafka)]
    kafka -.-> ledger[ledger-service]
    kafka -.-> payout[payout-service]
    kafka -.-> recon[recon-service]
    kafka -.-> notif[notification-service]
    acq -. settlement files .-> recon
    bff --> payment & ledger & payout & recon
    vault --- vaultdb[(vault PostgreSQL<br/>isolated network)]
    subgraph shared PostgreSQL 16, one database per service
      payment_db[(payment_db)]:::db
      ledger_db[(ledger_db)]:::db
      others[(acquirer / payout / recon / notification / admin)]:::db
    end
    classDef db fill:#f5f5f5,stroke:#999
```

| Service | Responsibility |
|---|---|
| `payment-service` | Public API, payment state machine, idempotency, installments, 3DS flow, routing, outbox |
| `vault-service` | PAN tokenization, envelope encryption, HMAC fingerprint; the only component in PCI scope |
| `acquirer-sim` | Two bank simulators (`acq-a`, `acq-b`): latency, declines, timeouts, 3DS ACS, settlement files, chargebacks |
| `ledger-service` | Double-entry journal, chart of accounts, balance projections, invariant checks |
| `payout-service` | Seller balances, commission, hold periods, payout batches, bank callbacks |
| `recon-service` | Settlement file import (Spring Batch), three-way matching, discrepancy queue |
| `notification-service` | HMAC-signed webhooks with backoff, DLQ and replay |
| `admin-bff` | Backend of the admin console: roles, append-only audit log, read-only ops API, Ops Assistant proxy |

## Run it

Requirements: Docker with Compose v2, about 6 GB of free memory for the stack. JDK 21 only if you build outside Docker.

```bash
cp .env.example .env                                  # change the passwords for anything shared
docker compose up -d --build --wait                   # builds all images, waits until every container is healthy
./scripts/compose-health.sh                           # health, Prometheus scraping and vault isolation checks
```

| What | Where |
|---|---|
| Services | `127.0.0.1:8081` payment · `8083` acquirer-sim · `8084` ledger · `8085` payout · `8086` recon · `8087` notification · `8088` admin-bff |
| vault-service | no host port by design; reachable only from `payment-service` and Prometheus |
| PostgreSQL | `127.0.0.1:15432` (one database and one role per service) |
| Prometheus / Grafana / Jaeger | `127.0.0.1:9090` / `127.0.0.1:3000` (dashboard *PayLab › Platform Health*) / `127.0.0.1:16686` |

Build and test without Docker images (Testcontainers still needs a Docker daemon):

```bash
./mvnw verify
```

## What Phase 0 proves

| Guarantee | Where it is enforced |
|---|---|
| Layering: thin controllers, `service` + `service.impl`, framework-free `domain`, handlers in `exception` | `platform/paylab-arch-rules` rules, run by every service's `ArchitectureTest` |
| No service imports another service's internals | `PaylabArchitectureRules.serviceIsolation`, per service |
| No `double` / `float` fields anywhere, no `BigDecimal` in domain | `NO_FLOATING_POINT_FIELDS`, `NO_BIG_DECIMAL_FIELDS_IN_DOMAIN` |
| The rules really fire | `PaylabArchitectureRulesTest` runs them against deliberately violating fixtures |
| Event envelope is a versioned JSON Schema (draft 2020-12), unknown fields rejected | `platform/paylab-contracts`, `SchemaRegistryTest` |
| Errors are RFC 7807 with stable `urn:paylab:problem:*` types and a correlation id; internals never leak | `platform/paylab-web`, `ProblemHandlingTest` |
| Each service boots against real PostgreSQL 16 and exposes health + Prometheus metrics | `*ApplicationTests` (Testcontainers) |
| One database and one role per service; vault on its own PostgreSQL and network | `compose.yaml`, `infra/postgres/init`, `scripts/compose-health.sh` |
| Line coverage ≥ 80 % on `domain`, `service` and money packages (`-Dcoverage.minimum` to change) | JaCoCo `check` in the parent POM |
| Container images are multi-stage and run as a non-root user | `infra/docker/service.Dockerfile` |
| Dependencies scanned for CVEs (CVSS ≥ 7 fails) | `.github/workflows/dependency-check.yml` (needs the `NVD_API_KEY` secret) |

## Payments API (Phase 1)

Amounts are integers in minor units (kuruş). Decimals are rejected, never truncated.

```bash
curl -i -X POST http://127.0.0.1:8081/api/v1/payments   -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1-attempt-1'   -d '{"merchantOrderRef":"order-1","currency":"TRY","lines":[
        {"lineRef":"L1","sellerId":"S1","amountMinor":60000,"commissionCategory":"ELECTRONICS"},
        {"lineRef":"L2","sellerId":"S2","amountMinor":30000,"commissionCategory":"FASHION"},
        {"lineRef":"L3","sellerId":"S3","amountMinor":10000,"commissionCategory":"BOOKS"}]}'
# 201 Created, Location: /api/v1/payments/pay_…   — then:
curl http://127.0.0.1:8081/api/v1/payments/pay_…
```

### Idempotency-Key semantics

| Situation | Response |
|---|---|
| First request with a key | executes; `201` |
| Same key while the first is still running | `409 IDEMPOTENCY_REQUEST_IN_PROGRESS`, nothing executed |
| Same key after completion | the **stored** response, same status and body, header `Idempotent-Replayed: true` |
| Same key, different body | `422 IDEMPOTENCY_KEY_REUSED`, nothing executed |
| Execution fails (e.g. database error) | `500`; the key is released so the client may retry with it |
| Basket breaks a business rule | `422 INVALID_BASKET`; the key is not consumed |
| Execution stalls past the lock TTL and another request takes over | the takeover wins; the stalled one gets `409 IDEMPOTENCY_LOCK_LOST` and its write rolls back |

How: the key is claimed with `INSERT … ON CONFLICT DO NOTHING` in its own committed transaction (so concurrent
duplicates see it), then the payment insert and the stored response commit together in one transaction (a stored
response exists if and only if the payment exists). Completion is fenced by a lock token, so an expired lock can
never yield two payments. The request fingerprint is SHA-256 over canonical JSON.

### Payment state machine

One explicit table (`PaymentStateMachine`), exhaustively tested over all 12 × 11 (state, event) pairs.

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> THREEDS_PENDING: THREEDS_STARTED
    CREATED --> AUTHORIZED: AUTH_APPROVED
    CREATED --> DECLINED: AUTH_DECLINED
    CREATED --> AUTH_UNKNOWN: AUTH_OUTCOME_UNKNOWN
    THREEDS_PENDING --> AUTHORIZED: AUTH_APPROVED
    THREEDS_PENDING --> DECLINED: AUTH_DECLINED
    THREEDS_PENDING --> AUTH_UNKNOWN: AUTH_OUTCOME_UNKNOWN
    AUTH_UNKNOWN --> AUTHORIZED: inquiry found auth
    AUTH_UNKNOWN --> DECLINED: inquiry found none
    AUTHORIZED --> CAPTURED
    AUTHORIZED --> VOIDED
    CAPTURED --> PARTIALLY_REFUNDED
    CAPTURED --> REFUNDED
    CAPTURED --> CHARGEBACK_OPEN
    PARTIALLY_REFUNDED --> PARTIALLY_REFUNDED: another partial refund
    PARTIALLY_REFUNDED --> REFUNDED
    PARTIALLY_REFUNDED --> CHARGEBACK_OPEN
    CHARGEBACK_OPEN --> CHARGEBACK_WON
    CHARGEBACK_OPEN --> CHARGEBACK_LOST
```

Illegal moves return `409 ILLEGAL_STATE_TRANSITION` with `currentStatus` and `event`. There is no retry edge out of
`AUTH_UNKNOWN`: only a status-inquiry result can leave it. Concurrent writers are stopped by optimistic locking
(`UPDATE … WHERE version = :expected`, `409 CONCURRENT_MODIFICATION`).

### Money and rounding

`Money` is `long` minor units + ISO-4217 `Currency`; overflow throws, currencies never mix, no floating point
anywhere (ArchUnit-enforced). Rates use an explicit `Rounding` (`HALF_UP`, `HALF_EVEN`, `DOWN`) in basis points.
Splits use the largest-remainder method: parts always sum to the total, each part is within one kuruş of its exact
share, ties go to the lower index, and negative totals mirror positive ones. Property tests check this over
20,000 seeded random cases per property (`AllocationPropertyTest`).

## Failure modes

| # | Scenario | Test |
|---|---|---|
| F2 | Same Idempotency-Key, concurrent requests | `IdempotencyConcurrencyIntegrationTest.f2_duplicatesWhileRunningGet409_andReplayReturnsTheStoredResponse`, `…f2_trueRaceOfTwentyIdenticalRequestsCreatesExactlyOnePayment`, `IdempotencyLockFencingIntegrationTest` |

The remaining scenarios (F1, F3–F12) are added with the phases that implement them.

## Repository layout

```
platform/   paylab-money · paylab-contracts · paylab-web · paylab-test-support · paylab-arch-rules
services/   payment · vault · acquirer-sim · ledger · payout · recon · notification · admin-bff
infra/      docker/ · postgres/ · prometheus/ · grafana/
scripts/    compose-health.sh
docs/       superpowers/specs/ (approved plan) · adr/ · runbooks/ and perf/ arrive with their phases
```

Package convention in every service (`com.ssay.paylab.<service>`):
`controller · dto · mapper · service · service.impl · domain · persistence · integration · messaging · config · exception`.

## Limitations

Simulated acquirers and simulated 3-D Secure; no real card schemes; not PCI-DSS certified.
TRY only; VAT is out of scope. These are restated, with any new ones, as each phase lands.
