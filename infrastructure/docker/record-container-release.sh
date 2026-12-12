#!/usr/bin/env bash
set -euo pipefail

notes=$(mktemp)
trap 'rm -f "$notes"' EXIT
commit_url="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/commit/$SHA"
image_names=$(jq -ber '.[]' <<< "$IMAGES")
mapfile -t names <<< "$image_names"
rows=()

for name in "${names[@]}"; do
  image="$IMAGE_PREFIX-$name"
  digest=$(bash infrastructure/docker/resolve-release-image.sh "$image:$TAG" "$SHA")
  if [[ -z "$digest" ]]; then
    printf 'Missing published image %s:%s\n' "$image" "$TAG" >&2
    exit 1
  fi
  printf -v row "| \`%s:%s\` | \`%s@%s\` |" "$image" "$TAG" "$image" "$digest"
  rows+=("$row")
done

{
  printf 'Commit [%s](%s) ([CI run](%s)).\n\n' "$SHA" "$commit_url" "$CI_URL"
  printf '| GHCR tag | Pull by digest |\n| --- | --- |\n'
  printf '%s\n' "${rows[@]}"
  printf '\nBuildKit attaches an SPDX SBOM to newly built images. Inspect it by digest:\n\n'
  printf '%s\n' '```bash' "docker buildx imagetools inspect <image>@<digest> --format '{{json .SBOM}}'" '```'
} >"$notes"

tag_ref="refs/tags/$TAG"
if remote_tag=$(git ls-remote --exit-code --refs origin "$tag_ref"); then
  if [[ "$remote_tag" != "$SHA"$'\t'"$tag_ref" ]]; then
    printf 'Git tag %s already points to a different object\n' "$TAG" >&2
    exit 1
  fi
  if release=$(gh api "repos/$GITHUB_REPOSITORY/releases/tags/$TAG" 2>&1); then
    body=$(jq -ber 'select(.draft == false) | .body' <<< "$release")
    for row in "${rows[@]}"; do
      if ! grep -Fxq -- "$row" <<< "$body"; then
        printf 'Image digest differs from the published release %s\n' "$TAG" >&2
        exit 1
      fi
    done
    cat "$notes" >>"$GITHUB_STEP_SUMMARY"
    exit 0
  fi
  if [[ "$release" != *'(HTTP 404)' ]]; then
    printf '%s\n' "$release" >&2
    exit 1
  fi
elif [[ "$?" != 2 ]]; then
  exit 1
else
  gh api --method POST "repos/$GITHUB_REPOSITORY/git/refs" -f ref="$tag_ref" -f sha="$SHA" >/dev/null
fi

gh release create "$TAG" --verify-tag --title "Container images $TAG" \
  --notes-file "$notes" --latest=false
cat "$notes" >>"$GITHUB_STEP_SUMMARY"
