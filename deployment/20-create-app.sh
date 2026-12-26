#!/bin/sh
# Sourced by the Postgres entrypoint after the PostGIS extension is installed.
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv app_password DB_PASSWORD
CREATE ROLE baumkataster LOGIN PASSWORD :'app_password';
CREATE SCHEMA baumkataster AUTHORIZATION baumkataster;
SQL
