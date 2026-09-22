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
  const response = await fetch(
    `${import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080"}${path}`,
    {
      ...init,
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`,
        ...init?.headers,
      },
    },
  );
  if (!response.ok) throw new Error("Không thể cập nhật dữ liệu phân quyền.");
  return response.json() as Promise<T>;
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
