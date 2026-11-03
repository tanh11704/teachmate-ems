#!/usr/bin/env bash
# Creates .env from .env.example with fresh random secrets. Secrets never leave the VPS.
set -euo pipefail
cd "$(dirname "$0")/.."

[[ ! -e .env ]] || { echo ".env already exists; edit it directly instead." >&2; exit 1; }

umask 077
while IFS= read -r line || [[ -n $line ]]; do
  if [[ $line == *=__GENERATE__ ]]; then
    key=${line%%=*}
    if [[ $key == AUTH_JWT_SECRET ]]; then
      # core-service requires Base64 with at least 32 random bytes.
      value=$(openssl rand -base64 48 | tr -d '\n')
    else
      value=$(openssl rand -hex 24)
    fi
    printf '%s=%s\n' "$key" "$value"
  else
    printf '%s\n' "$line"
  fi
done <.env.example >.env
chmod 600 .env

echo "Created .env with generated secrets. Fill in these values before deploying:"
grep -E '=CHANGE_ME$|^SMTP_PASSWORD=$' .env | cut -d= -f1
