#!/usr/bin/env bash
# Grants SYSTEM_ADMIN to an account that already signed up (and verified its email).
# Usage: scripts/grant-system-admin.sh you@example.com
# This bypasses the RBAC audit log on purpose: it only bootstraps the first admin.
set -euo pipefail
cd "$(dirname "$0")/.."

email=$(printf '%s' "${1:?Usage: scripts/grant-system-admin.sh <email>}" | tr '[:upper:]' '[:lower:]')

granted=$(docker compose exec -T postgres sh -c \
  'psql -v ON_ERROR_STOP=1 -qtA -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v email="$1"' sh "$email" <<'SQL'
WITH target AS (
  SELECT m.account_id, m.workspace_id
  FROM identity.accounts a
  JOIN identity.memberships m ON m.account_id = a.id
  WHERE a.email = :'email' AND m.status = 'ACTIVE'
  ORDER BY m.created_at
  LIMIT 1
)
INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at)
SELECT gen_random_uuid(), account_id, workspace_id, 'SYSTEM_ADMIN', 'ACTIVE', now()
FROM target
ON CONFLICT ON CONSTRAINT uk_membership_account_workspace_role DO UPDATE SET status = 'ACTIVE'
RETURNING account_id;
SQL
)

if [[ -z $granted ]]; then
  echo "No active account found for $email. Sign up at the auth web first." >&2
  exit 1
fi
echo "SYSTEM_ADMIN granted to $email ($granted). Sign in again at the admin web."
