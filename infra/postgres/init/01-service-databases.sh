#!/bin/sh
# Creates one database and one login role per service (non-negotiable: one database per service).
# Runs once, on first start of an empty data volume. Passwords come from the environment only.
set -eu

create_service_db() {
  role="$1"; db="$2"; password="$3"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres -v pw="$password" <<SQL
CREATE ROLE ${role} LOGIN PASSWORD :'pw';
CREATE DATABASE ${db} OWNER ${role};
REVOKE ALL ON DATABASE ${db} FROM PUBLIC;
GRANT CONNECT ON DATABASE ${db} TO ${role};
SQL
}

create_service_db payment_svc      payment_db      "$PAYMENT_DB_PASSWORD"
create_service_db acquirer_svc     acquirer_db     "$ACQUIRER_DB_PASSWORD"
create_service_db ledger_svc       ledger_db       "$LEDGER_DB_PASSWORD"
create_service_db payout_svc       payout_db       "$PAYOUT_DB_PASSWORD"
create_service_db recon_svc        recon_db        "$RECON_DB_PASSWORD"
create_service_db notification_svc notification_db "$NOTIFICATION_DB_PASSWORD"
create_service_db adminbff_svc     admin_db        "$ADMIN_DB_PASSWORD"
