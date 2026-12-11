import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
export type GuardianInvitation = {
  id: string;
  parentEmail: string;
  status: "PENDING" | "ACCEPTED" | "REVOKED" | "EXPIRED";
  expiresAt: string;
};
export type GuardianLink = {
  linkId: string;
  counterpartAccountId?: string | null;
  counterpartDisplayName: string | null;
  status: "ACTIVE" | "REVOKED";
  linkedAt: string;
  revokedAt: string | null;
  revokedByRole: "PARENT" | "STUDENT" | null;
  reason: string | null;
};
export type GuardianLinks = { invitations: GuardianInvitation[]; links: GuardianLink[] };
export function studentTenant(session: LoginSession) {
  return session.user.memberships.find(
    (m) => m.roles.includes("STUDENT") && m.permissions.includes("GUARDIAN_LINK_REQUEST"),
  )?.workspaceId;
}
function options(session: LoginSession, tenant: string, method: string, body?: object) {
  return {
    method,
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": tenant,
      "Content-Type": "application/json",
      ...(method === "POST" ? { "Idempotency-Key": crypto.randomUUID() } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  };
}
export function listGuardianLinks(base: string, s: LoginSession, t: string) {
  return requestApi<GuardianLinks>(base, "/api/v1/guardian-links/student", options(s, t, "GET"));
}
export function createGuardianInvitation(
  base: string,
  s: LoginSession,
  t: string,
  parentEmail: string,
) {
  return requestApi<{ invitation: GuardianInvitation; emailDelivered: boolean }>(
    base,
    "/api/v1/guardian-links/student/invitations",
    options(s, t, "POST", { parentEmail }),
  );
}
export function revokeGuardianInvitation(base: string, s: LoginSession, t: string, id: string) {
  return requestApi(
    base,
    `/api/v1/guardian-links/student/invitations/${encodeURIComponent(id)}`,
    options(s, t, "DELETE"),
  );
}
export function revokeGuardianLink(
  base: string,
  s: LoginSession,
  t: string,
  id: string,
  reason: string,
) {
  return requestApi(
    base,
    `/api/v1/guardian-links/${encodeURIComponent(id)}/revoke`,
    options(s, t, "POST", { reason }),
  );
}
