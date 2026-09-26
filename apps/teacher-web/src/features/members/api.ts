import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";

export type InvitationRole = "ORG_MANAGER" | "TEACHER" | "REVIEWER";
export type InvitationStatus = "PENDING" | "ACCEPTED" | "REVOKED" | "EXPIRED";

export type Invitation = {
  id: string;
  workspaceId: string;
  email: string;
  role: InvitationRole;
  status: InvitationStatus;
  expiresAt: string;
  createdAt: string;
  acceptedAt: string | null;
};

export type IssuedInvitation = {
  invitation: Invitation;
  code: string;
  acceptUrl: string;
  emailDelivered: boolean;
};

const headers = (session: LoginSession, workspaceId: string) => ({
  Authorization: `Bearer ${session.accessToken}`,
  "X-Tenant-Id": workspaceId,
});

export function listInvitations(baseUrl: string, session: LoginSession, workspaceId: string) {
  return requestApi<Invitation[]>(baseUrl, "/api/v1/organizations/current/invitations", {
    headers: headers(session, workspaceId),
  });
}

export function createInvitation(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  email: string,
  role: InvitationRole,
) {
  return requestApi<IssuedInvitation>(baseUrl, "/api/v1/organizations/current/invitations", {
    method: "POST",
    headers: {
      ...headers(session, workspaceId),
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify({ email, role }),
  });
}

export function revokeInvitation(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  invitationId: string,
) {
  return requestApi<Invitation>(
    baseUrl,
    `/api/v1/organizations/current/invitations/${invitationId}`,
    {
      method: "DELETE",
      headers: headers(session, workspaceId),
    },
  );
}
