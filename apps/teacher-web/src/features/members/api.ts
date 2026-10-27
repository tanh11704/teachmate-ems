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

export type MembershipStatus = "INVITED" | "ACTIVE" | "SUSPENDED" | "LEFT";
export type OrganizationMember = {
  membershipId: string;
  accountId: string;
  email: string;
  displayName: string | null;
  role: string;
  status: MembershipStatus;
  createdAt: string;
};
export type MembershipChange = {
  id: string;
  membershipId: string;
  actorAccountId: string;
  actorEmail: string | null;
  changeType: "ROLE_CHANGED" | "SUSPENDED" | "REACTIVATED";
  previousRole: string;
  newRole: string;
  previousStatus: MembershipStatus;
  newStatus: MembershipStatus;
  reason: string;
  changedAt: string;
};
const memberPath = "/api/v1/organizations/current/members";
export function listMembers(baseUrl: string, session: LoginSession, workspaceId: string) {
  return requestApi<OrganizationMember[]>(baseUrl, memberPath, {
    headers: headers(session, workspaceId),
  });
}
export function changeMemberRole(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  membershipId: string,
  role: InvitationRole,
  reason: string,
) {
  return requestApi<OrganizationMember>(baseUrl, `${memberPath}/${membershipId}/role`, {
    method: "PUT",
    headers: { ...headers(session, workspaceId), "Content-Type": "application/json" },
    body: JSON.stringify({ role, reason }),
  });
}
export function changeMemberStatus(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  membershipId: string,
  status: "ACTIVE" | "SUSPENDED",
  reason: string,
) {
  return requestApi<OrganizationMember>(baseUrl, `${memberPath}/${membershipId}/status`, {
    method: "PUT",
    headers: { ...headers(session, workspaceId), "Content-Type": "application/json" },
    body: JSON.stringify({ status, reason }),
  });
}
export function listMemberHistory(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  membershipId: string,
) {
  return requestApi<MembershipChange[]>(baseUrl, `${memberPath}/${membershipId}/history`, {
    headers: headers(session, workspaceId),
  });
}
