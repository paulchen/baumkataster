#!/usr/bin/env bash
# Write a complete schema dump atomically to a private, pre-existing directory.
set -euo pipefail
umask 077
directory=${1:?Usage: backup.sh /absolute/path/to/backup-directory}
[[ $directory == /* && -d $directory ]] || { echo "Invalid backup directory" >&2; exit 1; }
cd "$(dirname "$0")/.."
tmp=$(mktemp "$directory/.baumkataster.XXXXXXXX")
trap 'rm -f "$tmp"' EXIT
docker compose exec -T database pg_dump -U postgres -d baumkataster -Fc -n baumkataster > "$tmp"
docker compose exec -T database pg_restore --file=/dev/null < "$tmp"
archive="$directory/baumkataster-$(date -u +%Y%m%dT%H%M%SZ).dump"
ln "$tmp" "$archive"
echo "$archive"
