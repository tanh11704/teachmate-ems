import { AuditLog } from "../features/audit/AuditLog";
export function AuditPage({ token }: { token: string }) {
  return (
    <>
      <header className="mb-7">
        <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Identity</p>
        <h1 className="font-display mt-1 text-3xl font-bold">Nhật ký quyền</h1>
        <p className="text-muted mt-2">
          Tra cứu thay đổi vai trò và quyền. Các bản ghi chỉ được đọc.
        </p>
      </header>
      <AuditLog token={token} />
    </>
  );
}
