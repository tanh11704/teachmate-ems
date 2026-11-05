import { requestApi } from "@teachmate/api-client";

export type Portal = "EDUCATOR" | "STUDENT" | "PARENT" | "ADMIN";
export type RoleDefinition = {
  code: string;
  name: string;
  description: string;
  portal: Portal;
  systemRole: boolean;
};
export type PermissionDefinition = { code: string; name: string; description: string };

async function request<T>(path: string, token: string, init?: RequestInit): Promise<T> {
  return requestApi<T>(import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080", path, {
    ...init,
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${token}`,
      ...init?.headers,
    },
  });
}

export const listRoles = (token: string) => request<RoleDefinition[]>("/api/v1/rbac/roles", token);
export const listPermissions = (token: string) =>
  request<PermissionDefinition[]>("/api/v1/rbac/permissions", token);
export const getRolePermissions = (token: string, role: string) =>
  request<{ permissions: string[] }>(`/api/v1/rbac/roles/${role}/permissions`, token);
export const saveRolePermissions = (token: string, role: string, permissions: string[]) =>
  request<{ permissions: string[] }>(`/api/v1/rbac/roles/${role}/permissions`, token, {
    method: "PUT",
    body: JSON.stringify({ permissions }),
  });
export const createRole = (
  token: string,
  role: { code: string; name: string; description: string; portal: Portal; permissions: string[] },
) =>
  request<RoleDefinition>("/api/v1/rbac/roles", token, {
    method: "POST",
    body: JSON.stringify(role),
  });
export type PermissionOverride = { permissionCode: string; effect: "GRANT" | "DENY" };
export type AccountTarget = {
  id: string;
  email: string;
  status: string;
  workspaces: {
    id: string;
    name: string;
    roles: string[];
    inheritedPermissions: string[];
    effectivePermissions: string[];
  }[];
};
export const searchAccounts = (token: string, email: string) =>
  request<AccountTarget[]>(`/api/v1/rbac/accounts?email=${encodeURIComponent(email)}`, token);
export const getAccountOverrides = (token: string, accountId: string, workspaceId: string) =>
  request<PermissionOverride[]>(
    `/api/v1/rbac/accounts/${accountId}/workspaces/${workspaceId}/overrides`,
    token,
  );
export const saveAccountOverrides = (
  token: string,
  accountId: string,
  workspaceId: string,
  grants: string[],
  denies: string[],
) =>
  request<PermissionOverride[]>(
    `/api/v1/rbac/accounts/${accountId}/workspaces/${workspaceId}/overrides`,
    token,
    { method: "PUT", body: JSON.stringify({ grants, denies }) },
  );

export type AccessControlChangeType =
  "ROLE_CREATED" | "ROLE_UPDATED" | "ROLE_PERMISSIONS_REPLACED" | "ACCOUNT_OVERRIDES_REPLACED";
export type AccessControlSnapshot = {
  name?: string | null;
  description?: string | null;
  portal?: Portal | null;
  permissions?: string[] | null;
  grants?: string[] | null;
  denies?: string[] | null;
};
export type AccessControlAuditEvent = {
  id: string;
  changeType: AccessControlChangeType;
  actorAccountId: string;
  actorEmail: string | null;
  roleCode: string | null;
  targetAccountId: string | null;
  targetEmail: string | null;
  workspaceId: string | null;
  workspaceName: string | null;
  previousValue: AccessControlSnapshot | null;
  newValue: AccessControlSnapshot;
  changedAt: string;
};
export type AccessControlAuditPage = {
  items: AccessControlAuditEvent[];
  nextCursor: string | null;
  hasMore: boolean;
};
export function listAuditEvents(
  token: string,
  filters: { accountId?: string; roleCode?: string; cursor?: string; limit?: number } = {},
) {
  const query = new URLSearchParams();
  if (filters.accountId) query.set("accountId", filters.accountId);
  if (filters.roleCode) query.set("roleCode", filters.roleCode);
  if (filters.cursor) query.set("cursor", filters.cursor);
  if (filters.limit) query.set("limit", String(filters.limit));
  return request<AccessControlAuditPage>(`/api/v1/rbac/audit-events?${query}`, token);
}
