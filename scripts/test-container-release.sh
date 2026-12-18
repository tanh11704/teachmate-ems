#!/usr/bin/env bash
set -euo pipefail

export SHA=0123456789abcdef0123456789abcdef01234567
export TAG="sha-$SHA"
export IMAGE_PREFIX=ghcr.io/example/teachmate
export IMAGES='["core-service","ai-service","auth-web","teacher-web","student-web","parent-web","admin-web"]'
export GITHUB_SERVER_URL=https://github.com
export GITHUB_REPOSITORY=example/teachmate
export CI_URL=https://github.com/example/teachmate/actions/runs/123
export DIGEST=sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
export OTHER_DIGEST=sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
export GITHUB_STEP_SUMMARY="$fixture/summary" WRITES="$fixture/writes" NOTES="$fixture/notes"
export LOOKUP=present GIT_TAG=missing RELEASE=missing
release=infrastructure/docker/record-container-release.sh
lookup=infrastructure/docker/resolve-release-image.sh
ref="$IMAGE_PREFIX-core-service:$TAG"

docker() {
  [[ "$1 $2 $3" == 'buildx imagetools inspect' ]] || return 99
  case "$LOOKUP" in
    present) printf '%s %s\n' "$DIGEST" "$SHA" ;;
    changed) printf '%s %s\n' "$OTHER_DIGEST" "$SHA" ;;
    missing) printf 'ERROR: %s: not found\n' "$4" >&2; return 1 ;;
    wrong-revision) printf '%s %040d\n' "$DIGEST" 0 ;;
    unauthorized) printf 'ERROR: unauthorized\n' >&2; return 1 ;;
    missing-config) printf 'ERROR: %s@%s: not found\n' "$4" "$DIGEST" >&2; return 1 ;;
    partial)
      if [[ "$4" == "$IMAGE_PREFIX-admin-web:$TAG" ]]; then
        printf 'ERROR: %s: not found\n' "$4" >&2
        return 1
      fi
      printf '%s %s\n' "$DIGEST" "$SHA"
      ;;
    *) return 99 ;;
  esac
}

git() {
  [[ "$*" == "ls-remote --exit-code --refs origin refs/tags/$TAG" ]] || return 99
  case "$GIT_TAG" in
    missing) return 2 ;;
    correct) printf '%s\trefs/tags/%s\n' "$SHA" "$TAG" ;;
    wrong) printf '%040d\trefs/tags/%s\n' 0 "$TAG" ;;
    *) return 99 ;;
  esac
}

gh() {
  case "$1 $2" in
    'api --method')
      [[ "$*" == "api --method POST repos/$GITHUB_REPOSITORY/git/refs -f ref=refs/tags/$TAG -f sha=$SHA" ]] || return 99
      echo tag >>"$WRITES"
      ;;
    "api repos/$GITHUB_REPOSITORY/releases/tags/$TAG")
      if [[ "$RELEASE" == missing ]]; then
        echo 'gh: Not Found (HTTP 404)' >&2
        return 1
      fi
      jq -n --rawfile body "$NOTES" '{draft:false, body:$body}'
      ;;
    'release create')
      [[ "$3 $4 $7 $9" == "$TAG --verify-tag --notes-file --latest=false" ]] || return 99
      cp "$8" "$NOTES"
      echo release >>"$WRITES"
      ;;
    *) return 99 ;;
  esac
}
export -f docker git gh

must_fail() {
  if "$@" >"$fixture/failure" 2>&1; then
    printf 'Expected a failure: %s\n' "$*" >&2
    exit 1
  fi
}

[[ "$(bash "$lookup" "$ref" "$SHA")" == "$DIGEST" ]]
missing_digest=$(LOOKUP=missing bash "$lookup" "$ref" "$SHA")
[[ -z "$missing_digest" ]]
must_fail env LOOKUP=wrong-revision bash "$lookup" "$ref" "$SHA"
must_fail env LOOKUP=unauthorized bash "$lookup" "$ref" "$SHA"
must_fail env LOOKUP=missing-config bash "$lookup" "$ref" "$SHA"

must_fail env LOOKUP=partial bash "$release"
[[ ! -e "$WRITES" ]]
must_fail env GIT_TAG=wrong bash "$release"
[[ ! -e "$WRITES" ]]

bash "$release"
[[ "$(cat "$WRITES")" == $'tag\nrelease' ]]
[[ "$(grep -Fc "@$DIGEST" "$NOTES")" == 7 ]]
for image in core-service ai-service auth-web teacher-web student-web parent-web admin-web; do
  grep -Fq "$IMAGE_PREFIX-$image:$TAG" "$NOTES"
  grep -Fq "$IMAGE_PREFIX-$image@$DIGEST" "$NOTES"
done
grep -Fq "/commit/$SHA" "$NOTES"
grep -Fq "$CI_URL" "$NOTES"
cmp "$NOTES" "$GITHUB_STEP_SUMMARY"

GIT_TAG=correct RELEASE=published bash "$release"
[[ "$(cat "$WRITES")" == $'tag\nrelease' ]]
must_fail env GIT_TAG=correct RELEASE=published LOOKUP=changed bash "$release"
[[ "$(cat "$WRITES")" == $'tag\nrelease' ]]

GIT_TAG=correct RELEASE=missing bash "$release"
[[ "$(cat "$WRITES")" == $'tag\nrelease\nrelease' ]]
echo 'Container release tests passed.'
