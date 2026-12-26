#!/usr/bin/env bash
# Read a trusted application schema dump from stdin. Never use the active project.
set -euo pipefail
cd "$(dirname "$0")/.."
project="baum-restore-$(openssl rand -hex 8)"
POSTGRES_PASSWORD=$(openssl rand -hex 32)
DB_PASSWORD=$(openssl rand -hex 32)
export POSTGRES_PASSWORD DB_PASSWORD
compose=(docker compose --env-file /dev/null -p "$project" -f compose.yaml)
trap '"${compose[@]}" down -v >&2' EXIT
"${compose[@]}" up --wait -d database </dev/null >&2
db=("${compose[@]}" exec -T database)
"${db[@]}" psql -X -U postgres -d baumkataster -c 'DROP SCHEMA baumkataster RESTRICT' </dev/null >&2
"${db[@]}" pg_restore -U postgres -d baumkataster --single-transaction
"${db[@]}" psql -X -U baumkataster -d baumkataster -v ON_ERROR_STOP=1 < deployment/verify.sql
