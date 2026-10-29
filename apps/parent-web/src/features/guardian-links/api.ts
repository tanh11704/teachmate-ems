import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
export type LinkedChild = {
  linkId: string;
  studentId: string;
  studentDisplayName: string | null;
  linkedAt: string;
};
export function parentTenant(session: LoginSession) {
  return session.user.memberships.find(
    (m) => m.roles.includes("PARENT") && m.permissions.includes("CHILD_PROGRESS_READ"),
  )?.workspaceId;
}
function options(session: LoginSession, tenant: string, body?: object) {
  return {
    method: body ? "POST" : "GET",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": tenant,
      "Content-Type": "application/json",
      ...(body ? { "Idempotency-Key": crypto.randomUUID() } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  };
}
export function listLinkedChildren(base: string, session: LoginSession, tenant: string) {
  return requestApi<LinkedChild[]>(
    base,
    "/api/v1/guardian-links/children",
    options(session, tenant),
  );
}
export function acceptGuardianInvitation(
  base: string,
  session: LoginSession,
  tenant: string,
  secret: string,
) {
  return requestApi<LinkedChild>(
    base,
    "/api/v1/guardian-links/accept",
    options(session, tenant, { secret }),
  );
}
export function revokeGuardianLink(
  base: string,
  session: LoginSession,
  tenant: string,
  id: string,
  reason?: string,
) {
  return requestApi(
    base,
    `/api/v1/guardian-links/${encodeURIComponent(id)}/revoke`,
    options(session, tenant, { reason }),
  );
}
