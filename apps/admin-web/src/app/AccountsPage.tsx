import { useEffect, useState } from "react";
import { AccountOverrideManager } from "../features/rbac/AccountOverrideManager";
import { listPermissions, type PermissionDefinition } from "../features/rbac/api";
export function AccountsPage({ token }: { token: string }) {
  const [permissions, setPermissions] = useState<PermissionDefinition[]>([]);
  useEffect(() => {
    void listPermissions(token).then(setPermissions);
  }, [token]);
  return (
    <>
      <header className="mb-7">
        <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Identity</p>
        <h1 className="font-display mt-1 text-3xl font-bold">Tài khoản</h1>
        <p className="text-muted mt-2">
          Tìm người dùng và điều chỉnh ngoại lệ quyền trong từng workspace.
        </p>
      </header>
      <AccountOverrideManager token={token} permissions={permissions} />
    </>
  );
}
