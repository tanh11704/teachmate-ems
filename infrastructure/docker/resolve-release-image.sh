#!/usr/bin/env bash
set -euo pipefail

ref=$1
sha=$2

# Treat only a missing tag as permission to build. A failed registry or config read is an error.
format='{{.Manifest.Digest}} {{index .Image.Config.Labels "org.opencontainers.image.revision"}}'
if ! result=$(docker buildx imagetools inspect "$ref" --format "$format" 2>&1); then
  if [[ "$result" == "ERROR: $ref: not found" ]]; then
    exit 0
  fi
  printf '%s\n' "$result" >&2
  exit 1
fi

revision=${result#* }
digest=${result%% *}
if [[ ! "$digest" =~ ^sha256:[0-9a-f]{64}$ || "$revision" != "$sha" ]]; then
  printf 'Cannot verify the digest and revision of %s\n' "$ref" >&2
  exit 1
fi
printf '%s\n' "$digest"
