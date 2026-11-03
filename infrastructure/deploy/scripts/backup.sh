#!/usr/bin/env bash
# Usage: scripts/backup.sh [nightly|pre-deploy]
# nightly: PostgreSQL + MinIO, kept 7 days. pre-deploy: PostgreSQL only, last 5 kept.
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077

label=${1:-nightly}
[[ $label == nightly || $label == pre-deploy ]] || { echo "Unknown backup label: $label" >&2; exit 2; }
stamp=$(date +%Y%m%d-%H%M%S)
mkdir -p backups

dump="backups/postgres-$label-$stamp.dump"
docker compose exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom' >"$dump.tmp"
mv "$dump.tmp" "$dump"
echo "PostgreSQL backup: $dump ($(du -h "$dump" | cut -f1))"

if [[ $label == nightly ]]; then
  docker run --rm --volumes-from "$(docker compose ps -q minio):ro" -v "$PWD/backups:/backup" alpine:3.22 \
    tar czf "/backup/minio-$stamp.tar.gz" -C /data .
  echo "MinIO backup: backups/minio-$stamp.tar.gz"
  find backups -maxdepth 1 \( -name 'postgres-nightly-*.dump' -o -name 'minio-*.tar.gz' \) -mtime +7 -delete
else
  # Timestamped names sort chronologically.
  find backups -maxdepth 1 -name 'postgres-pre-deploy-*.dump' | sort -r | tail -n +6 |
    while IFS= read -r old; do rm -- "$old"; done
fi
