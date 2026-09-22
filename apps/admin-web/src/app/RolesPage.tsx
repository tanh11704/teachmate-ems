import { RoleManager } from "../features/rbac/RoleManager";
export function RolesPage({ token }: { token: string }) {
  return (
    <>
      <header className="mb-7">
        <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Access control</p>
        <h1 className="font-display mt-1 text-3xl font-bold">Vai trò & quyền</h1>
        <p className="text-muted mt-2">Tạo vai trò theo portal và thiết lập các quyền mặc định.</p>
      </header>
      <RoleManager token={token} />
    </>
  );
}
