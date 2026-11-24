import { requestApi } from "@teachmate/api-client";

export type AccountStatus = "PENDING_VERIFICATION" | "ACTIVE" | "SUSPENDED" | "DISABLED";
export type WorkspaceType = "PERSONAL" | "ORGANIZATION" | "PLATFORM" | "ACCOUNT";
export type WorkspaceStatus = "ACTIVE" | "SUSPENDED";
export type MembershipStatus = "INVITED" | "ACTIVE" | "SUSPENDED" | "LEFT";
export type PlatformAdminActionType =
  "ACCOUNT_LOCKED" | "ACCOUNT_UNLOCKED" | "TENANT_LOCKED" | "TENANT_UNLOCKED";

export type AdminAccountSummary = {
  id: string;
  email: string;
  displayName: string | null;
  status: AccountStatus;
  createdAt: string;
  activeWorkspaceCount: number;
};
export type AdminTenantSummary = {
  id: string;
  name: string;
  slug: string;
  type: WorkspaceType;
  status: WorkspaceStatus;
  activeMemberCount: number;
  createdAt: string;
};
export type PlatformAdminAction = {
  id: string;
  actionType: PlatformAdminActionType;
  actor: { id: string; email: string };
  targetAccountId: string | null;
  targetAccountEmail: string | null;
  targetWorkspaceId: string | null;
  targetWorkspaceName: string | null;
  previousStatus: string;
  newStatus: string;
  reason: string;
  occurredAt: string;
};
export type PlatformAdminActionPage = {
  items: PlatformAdminAction[];
  nextCursor: string | null;
  hasMore: boolean;
};
export type AccountScope = {
  summary: AdminAccountSummary;
  platformAdmin: boolean;
  memberships: {
    workspaceId: string;
    workspaceName: string;
    workspaceType: WorkspaceType;
    workspaceStatus: WorkspaceStatus;
    role: string;
    membershipStatus: MembershipStatus;
  }[];
  effectivePermissionsByWorkspace: Record<string, string[]>;
  latestAction: PlatformAdminAction | null;
};
export type TenantScope = {
  summary: AdminTenantSummary;
  memberCountsByRole: Record<string, number>;
  memberCountsByStatus: Record<string, number>;
  owners: { email: string; displayName: string | null }[];
  latestAction: PlatformAdminAction | null;
};

export type DirectoryKind = "accounts" | "tenants";
export type AccountSearch = { q?: string; status?: AccountStatus; limit?: number };
export type TenantSearch = {
  q?: string;
  type?: WorkspaceType;
  status?: WorkspaceStatus;
  limit?: number;
};
export type ActionQuery = {
  accountId?: string;
  workspaceId?: string;
  limit?: number;
  cursor?: string;
};

function query(values: Record<string, string | number | undefined>) {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined && value !== "") params.set(key, String(value));
  }
  const text = params.toString();
  return text ? `?${text}` : "";
}

export function platformAdminApi(token: string) {
  function request<T>(path: string, method = "GET", body?: unknown) {
    return requestApi<T>(
      import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
      `/api/v1/admin${path}`,
      {
        method,
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      },
    );
  }
  const lockPath = (kind: DirectoryKind, id: string, lock: boolean) =>
    `/${kind}/${encodeURIComponent(id)}/${lock ? "lock" : "unlock"}`;
  return {
    searchAccounts: (search: AccountSearch) =>
      request<AdminAccountSummary[]>(`/accounts${query(search)}`),
    searchTenants: (search: TenantSearch) =>
      request<AdminTenantSummary[]>(`/tenants${query(search)}`),
    accountScope: (accountId: string) =>
      request<AccountScope>(`/accounts/${encodeURIComponent(accountId)}/scope`),
    tenantScope: (workspaceId: string) =>
      request<TenantScope>(`/tenants/${encodeURIComponent(workspaceId)}/scope`),
    changeLock: (kind: DirectoryKind, id: string, lock: boolean, reason: string) =>
      request<PlatformAdminAction>(lockPath(kind, id, lock), "POST", { reason }),
    actions: (filters: ActionQuery = {}) =>
      request<PlatformAdminActionPage>(`/actions${query(filters)}`),
  };
}

export type PlatformAdminApi = ReturnType<typeof platformAdminApi>;
