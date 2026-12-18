#!/usr/bin/env bash
# Deploys one immutable image tag. Called by CD over SSH; also usable by hand for rollback:
#   scripts/deploy.sh sha-<40-char commit>
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077

tag=${1:?Usage: scripts/deploy.sh sha-<commit>}
[[ $tag =~ ^sha-[0-9a-f]{40}$ ]] || { echo "Invalid image tag: $tag" >&2; exit 2; }
[[ -f .env ]] || { echo ".env is missing; run scripts/init-env.sh first." >&2; exit 1; }
if unset_keys=$(grep -E '=(CHANGE_ME|__GENERATE__)$|^SMTP_PASSWORD=$' .env | cut -d= -f1) &&
  [[ -n $unset_keys ]]; then
  echo "Fill in these .env values before deploying:" >&2
  echo "$unset_keys" >&2
  exit 1
fi

mkdir -p backups .release
previous=$(cat .release/current 2>/dev/null || true)

if docker compose ps --status running --services 2>/dev/null | grep -qx postgres; then
  scripts/backup.sh pre-deploy
fi

echo "==> Deploying $tag (previous: ${previous:-none})"
# Verify all active images are available before pointing .env at the new release.
# sha-* tags are immutable, so an image already on the host never needs pulling again.
IMAGE_TAG="$tag" docker compose pull --quiet --policy missing

# Rewrite in place (keeps the inode and chmod 600); portable across GNU and BSD sed.
sed "s/^IMAGE_TAG=.*/IMAGE_TAG=$tag/" .env >.env.tmp && cat .env.tmp >.env && rm .env.tmp

# CD can replace single-file bind mounts with a new inode. Include the
# effective routing file and the rendered monitoring settings in the hash.
active_services=$(docker compose config --services)
config_files=(Caddyfile prometheus.yml grafana-datasources.yaml
  observability/rules.yaml observability/alertmanager.yaml observability/grafana-provider.yaml)
monitoring_config=
if grep -qx prometheus <<<"$active_services"; then
  monitoring_config=$(docker compose config prometheus)
fi
if grep -qx alertmanager <<<"$active_services"; then
  alertmanager_config=$(docker compose config --environment |
    sed -n 's/^OBSERVABILITY_ALERTMANAGER_CONFIG=//p')
  if [[ -n $alertmanager_config ]]; then
    config_files+=("$alertmanager_config")
  fi
fi
config_hash=$(
  {
    sha256sum -- "${config_files[@]}" || exit 1
    printf '%s\n' "$monitoring_config"
  } | sha256sum | cut -d' ' -f1
)

if ! docker compose up -d --remove-orphans --wait --wait-timeout 600; then
  echo "==> Deployment of $tag did not become healthy" >&2
  docker compose ps -a >&2
  docker compose logs --tail 150 core-service >&2 || true
  if grep -qx ai-service <<<"$active_services"; then
    docker compose logs --tail 150 ai-service >&2 || true
  fi
  exit 1
fi

if [[ $config_hash != "$(cat .release/config-hash 2>/dev/null || true)" ]]; then
  mapfile -t refresh_services < <(grep -xE 'caddy|prometheus|grafana|alertmanager' <<<"$active_services")
  docker compose up -d --force-recreate --wait --wait-timeout 300 "${refresh_services[@]}"
  echo "$config_hash" >.release/config-hash
fi

if [[ -n $previous && $previous != "$tag" ]]; then
  echo "$previous" >.release/previous
fi
echo "$tag" >.release/current
echo "$(date '+%Y-%m-%dT%H:%M:%S%z') $tag" >>.release/history

# Rollback images can be pulled again from GHCR, so only keep the last week locally.
docker image prune -af --filter "until=168h" >/dev/null
echo "==> $tag is live"
