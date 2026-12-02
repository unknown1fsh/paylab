#!/usr/bin/env bash
# Verifies the running compose stack: every service is healthy through its host port,
# Prometheus scrapes all eight services, and the vault network isolation holds.
set -euo pipefail

fail() { echo "FAIL: $*" >&2; exit 1; }
pass() { echo "ok   $*"; }

declare -A PORTS=(
  [payment-service]=8081 [acquirer-sim]=8083 [ledger-service]=8084 [payout-service]=8085
  [recon-service]=8086 [notification-service]=8087 [admin-bff]=8088
)

for svc in "${!PORTS[@]}"; do
  body=$(curl -fsS "http://127.0.0.1:${PORTS[$svc]}/actuator/health") || fail "$svc health endpoint unreachable"
  [[ "$body" == *'"status":"UP"'* ]] || fail "$svc not UP: $body"
  pass "$svc UP on :${PORTS[$svc]}"
done

# vault-service has no host port; check it from inside its allowed peer.
docker compose exec -T payment-service wget -qO- http://vault-service:8080/actuator/health | grep -q '"status":"UP"' \
  || fail "vault-service not UP from payment-service"
pass "vault-service UP (reachable from payment-service)"

# Isolation, checked at TCP level (positive controls first, so a broken probe cannot pass silently).
tcp() { docker compose exec -T "$1" nc -z -w 3 "$2" "$3" >/dev/null 2>&1; }

tcp payment-service vault-service 8080   || fail "probe broken: payment-service should reach vault-service"
tcp vault-service vault-postgres 5432    || fail "probe broken: vault-service should reach vault-postgres"
pass "positive controls: payment -> vault, vault -> vault-postgres"

tcp ledger-service vault-service 8080    && fail "ledger-service can reach vault-service"
pass "ledger-service cannot reach vault-service"
tcp payment-service vault-postgres 5432  && fail "payment-service can reach vault-postgres"
pass "payment-service cannot reach vault-postgres"
tcp admin-bff vault-postgres 5432        && fail "admin-bff can reach vault-postgres"
pass "admin-bff cannot reach vault-postgres"

# Prometheus sees all eight services as up.
up=0
for _ in $(seq 1 12); do
  up=$(curl -fsS 'http://127.0.0.1:9090/api/v1/query?query=sum(up%7Bjob%3D%22paylab-services%22%7D)' \
        | sed -E 's/.*"value":\[[^,]+,"([0-9]+)"\].*/\1/')
  [[ "$up" == "8" ]] && break
  sleep 5
done
[[ "$up" == "8" ]] || fail "Prometheus reports $up/8 services up"
pass "Prometheus scrapes 8/8 services"

curl -fsS http://127.0.0.1:3000/api/health >/dev/null || fail "Grafana unhealthy"
pass "Grafana healthy"
curl -fsS http://127.0.0.1:16686/ >/dev/null || fail "Jaeger UI unreachable"
pass "Jaeger UI reachable"

echo "All Phase 0 stack checks passed."
