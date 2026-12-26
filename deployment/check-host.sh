#!/usr/bin/env bash
# Run on the Docker host with the project's .env and access to the backup volume.
set -euo pipefail
directory=${1:?Usage: check-host.sh /absolute/path/to/backup-directory}
[[ $directory == /* && -d $directory ]] || { echo "Invalid backup directory" >&2; exit 1; }
cd "$(dirname "$0")/.."
failed=0
problem() {
    echo "$1" >&2
    failed=1
}

archive=$(find "$directory" -maxdepth 1 -type f -name 'baumkataster-*.dump' -size +0c -mmin "-${BACKUP_MAX_MINUTES:-2160}" -print -quit)
[[ -n $archive ]] || problem "Missing or stale database backup"

# Check the actual data mount, which may be on a different device from the checkout.
for location in database backups; do
    if [[ $location == database ]]; then
        usage=$(docker compose exec -T database df -Pk /var/lib/postgresql)
    else
        usage=$(df -Pk "$directory")
    fi
    percent=$(awk 'NR == 2 { sub(/%$/, "", $5); print $5 }' <<<"$usage")
    [[ $percent =~ ^[0-9]+$ && $percent -lt ${DISK_MAX_PERCENT:-85} ]] || problem "$location disk usage: $percent%"
done
exit "$failed"
