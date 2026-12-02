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
| 0 | Repo skeleton, Maven modules, contracts module, compose, CI, ArchUnit baseline | ✅ done locally; CI runs on first push |
| 1 | payment-service core: basket, state machine, idempotency, Money + rounding | next |
| 2–14 | Vault, acquirers + routing, outbox/Kafka, ledger, installments, payouts, chargebacks, reconciliation, webhooks, observability, k6 lab, console, docs | planned |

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

## Repository layout

```
platform/   paylab-contracts · paylab-web · paylab-test-support · paylab-arch-rules
services/   payment · vault · acquirer-sim · ledger · payout · recon · notification · admin-bff
infra/      docker/ · postgres/ · prometheus/ · grafana/
scripts/    compose-health.sh
docs/       superpowers/specs/ (approved plan); adr/, runbooks/, perf/ arrive with their phases
```

Package convention in every service (`com.ssay.paylab.<service>`):
`controller · dto · mapper · service · service.impl · domain · persistence · integration · messaging · config · exception`.

## Limitations

Simulated acquirers and simulated 3-D Secure; no real card schemes; not PCI-DSS certified.
TRY only; VAT is out of scope. These are restated, with any new ones, as each phase lands.
