#!/usr/bin/env bash
# Private project, loopback-only random port and disposable data. Ignore the user's .env.
set -euo pipefail
cd "$(dirname "$0")/../.."
project="baum-bench-$(openssl rand -hex 6)"
export BACKEND_PORT=0 IMPORT_ENABLED=false IMPORT_INITIAL_ENABLED=false API_MAX_MARKERS=5000
POSTGRES_PASSWORD=$(openssl rand -hex 32)
DB_PASSWORD=$(openssl rand -hex 32)
export POSTGRES_PASSWORD DB_PASSWORD
compose=(docker compose --env-file /dev/null -p "$project" -f compose.yaml -f compose.local.yaml -f backend/benchmark/compose.yaml)

cleanup_benchmark() {
    "${compose[@]}" down -v
    docker image rm "$project:test" >/dev/null 2>&1 || true
}
trap cleanup_benchmark EXIT

"${compose[@]}" up --wait -d --build
"${compose[@]}" exec -T database psql -U postgres -d baumkataster -v ON_ERROR_STOP=1 < backend/benchmark/seed.sql
address=$("${compose[@]}" port backend 8080)
python3 backend/benchmark/load.py "${address##*:}" "$@"
