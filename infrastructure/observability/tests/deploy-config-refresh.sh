#!/usr/bin/env bash
set -euo pipefail

deploy_dir=$(cd "$(dirname "$0")/../../deploy" && pwd)
fixture=$(mktemp -d "${TMPDIR:-/tmp}/tm126-deploy.XXXXXX")
trap '[[ $fixture == "${TMPDIR:-/tmp}"/tm126-deploy.* ]] && rm -rf -- "$fixture"' EXIT
mkdir -p "$fixture/deploy/scripts" "$fixture/deploy/observability" "$fixture/bin"
cp "$deploy_dir/scripts/deploy.sh" "$fixture/deploy/scripts/"
cp "$deploy_dir/"{Caddyfile,prometheus.yml,grafana-datasources.yaml} "$fixture/deploy/"
cp "$deploy_dir/observability/"{rules.yaml,alertmanager.yaml,grafana-provider.yaml} "$fixture/deploy/observability/"
printf 'IMAGE_TAG=placeholder\n' >"$fixture/deploy/.env"

export TEST_DOCKER_LOG="$fixture/docker.log"
export PATH="$fixture/bin:$PATH"
cat >"$fixture/bin/docker" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
case "$*" in
  'compose config --services')
    printf 'caddy\ncore-service\n'
    if [[ ${TEST_OBSERVABILITY_ENABLED:-true} == true ]]; then
      printf 'prometheus\ngrafana\nalertmanager\n'
    fi
    ;;
  'compose config prometheus')
    printf 'core_metrics_expected: %s\n' "${TEST_METRICS_EXPECTED:-false}"
    ;;
  'compose config --environment')
    printf 'OBSERVABILITY_ALERTMANAGER_CONFIG=%s\n' "${TEST_ALERTMANAGER_CONFIG:-}"
    ;;
  'compose ps --status running --services'|'compose pull --quiet --policy missing'|'image prune -af --filter until=168h') ;;
  'compose up -d --remove-orphans --wait --wait-timeout 600') ;;
  'compose up -d --force-recreate '*)
    printf '%s\n' "$*" >>"$TEST_DOCKER_LOG"
    [[ ${TEST_REFRESH_SUCCEEDS:-true} == true ]]
    ;;
  *) printf 'Unexpected Docker command: %s\n' "$*" >&2; exit 1 ;;
esac
EOF
chmod +x "$fixture/bin/docker"

deploy() {
  : >"$TEST_DOCKER_LOG"
  bash "$fixture/deploy/scripts/deploy.sh" "sha-1111111111111111111111111111111111111111" >/dev/null
}

replace_file() {
  local file=$1
  cp -- "$file" "$file.new"
  printf '\n# fixture update\n' >>"$file.new"
  mv -- "$file.new" "$file"
}

expect_refresh() {
  deploy
  grep -qxF "compose up -d --force-recreate --wait --wait-timeout 300 $*" "$TEST_DOCKER_LOG"
}

expect_refresh caddy prometheus grafana alertmanager
deploy
[[ ! -s $TEST_DOCKER_LOG ]]

for file in rules.yaml alertmanager.yaml grafana-provider.yaml; do
  replace_file "$fixture/deploy/observability/$file"
  expect_refresh caddy prometheus grafana alertmanager
done

export TEST_ALERTMANAGER_CONFIG='local routes.yaml'
cp "$fixture/deploy/observability/alertmanager.yaml" "$fixture/deploy/$TEST_ALERTMANAGER_CONFIG"
expect_refresh caddy prometheus grafana alertmanager
replace_file "$fixture/deploy/$TEST_ALERTMANAGER_CONFIG"
expect_refresh caddy prometheus grafana alertmanager

export TEST_METRICS_EXPECTED=true
export TEST_REFRESH_SUCCEEDS=false
previous_hash=$(cat "$fixture/deploy/.release/config-hash")
if deploy; then
  echo 'Expected an unsuccessful config refresh' >&2
  exit 1
fi
[[ $(cat "$fixture/deploy/.release/config-hash") == "$previous_hash" ]]
unset TEST_REFRESH_SUCCEEDS
expect_refresh caddy prometheus grafana alertmanager

export TEST_OBSERVABILITY_ENABLED=false
export TEST_ALERTMANAGER_CONFIG='missing-while-disabled.yaml'
expect_refresh caddy
deploy
[[ ! -s $TEST_DOCKER_LOG ]]

echo 'Deploy config refresh tests passed'
