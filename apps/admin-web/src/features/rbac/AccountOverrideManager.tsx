import { useState, type SyntheticEvent } from "react";
import type { AccountTarget, PermissionDefinition } from "./api";
import { getAccountOverrides, saveAccountOverrides, searchAccounts } from "./api";

export function AccountOverrideManager({
  token,
  permissions,
}: {
  token: string;
  permissions: PermissionDefinition[];
}) {
  const [email, setEmail] = useState("");
  const [results, setResults] = useState<AccountTarget[]>([]);
  const [account, setAccount] = useState<AccountTarget>();
  const [workspaceId, setWorkspaceId] = useState("");
  const [effects, setEffects] = useState<Record<string, "DEFAULT" | "GRANT" | "DENY">>({});
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const selectedWorkspace = account?.workspaces.find((workspace) => workspace.id === workspaceId);

  function isEffective(permissionCode: string) {
    const effect = effects[permissionCode] ?? "DEFAULT";
    if (effect === "GRANT") return true;
    if (effect === "DENY") return false;
    return selectedWorkspace?.inheritedPermissions.includes(permissionCode) ?? false;
  }

  async function find(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    try {
      const values = await searchAccounts(token, email);
      setResults(values);
      setNotice(
        values.length ? `Tìm thấy ${values.length} tài khoản.` : "Không tìm thấy tài khoản.",
      );
    } catch (reason) {
      setError(messageOf(reason));
    }
  }

  async function selectWorkspace(nextAccount: AccountTarget, nextWorkspaceId: string) {
    setError("");
    try {
      setAccount(nextAccount);
      setWorkspaceId(nextWorkspaceId);
      const values = await getAccountOverrides(token, nextAccount.id, nextWorkspaceId);
      setEffects(Object.fromEntries(values.map((value) => [value.permissionCode, value.effect])));
      setNotice("Đã tải override hiện tại.");
    } catch (reason) {
      setError(messageOf(reason));
    }
  }

  async function save() {
    const grants = Object.entries(effects)
      .filter(([, effect]) => effect === "GRANT")
      .map(([code]) => code);
    const denies = Object.entries(effects)
      .filter(([, effect]) => effect === "DENY")
      .map(([code]) => code);
    if (!account) return;
    setError("");
    try {
      await saveAccountOverrides(token, account.id, workspaceId, grants, denies);
      setNotice("Đã lưu override theo account và workspace.");
    } catch (reason) {
      setError(messageOf(reason));
    }
  }

  return (
    <section className="border-line bg-paper mt-6 rounded-2xl border p-6">
      <p className="text-brand text-xs font-bold uppercase tracking-[.16em]">Account overrides</p>
      <h2 className="mt-1 text-2xl font-bold">Ngoại lệ quyền theo workspace</h2>
      <p className="text-muted mt-2 max-w-2xl text-sm">
        Tìm tài khoản bằng email, sau đó chọn không gian làm việc cần điều chỉnh. Bạn không cần biết
        ID nội bộ.
      </p>
      <form className="mt-5 flex gap-3" onSubmit={(event) => void find(event)}>
        <input
          required
          minLength={3}
          value={email}
          onChange={(event) => setEmail(event.target.value)}
          placeholder="Nhập email, ví dụ an.nguyen@example.com"
          className="border-line min-w-0 flex-1 rounded-xl border px-3 py-2"
        />
        <button className="bg-ink text-paper cursor-pointer rounded-xl px-5 py-2 font-semibold">
          Tìm kiếm
        </button>
      </form>
      {notice && <p className="mt-4 text-sm text-emerald-700">{notice}</p>}
      {error && <p className="mt-4 text-sm text-red-700">{error}</p>}
      {results.length > 0 && (
        <div className="mt-4 grid gap-3">
          {results.map((result) => (
            <article key={result.id} className="border-line rounded-xl border p-4">
              <div className="flex items-center justify-between">
                <div>
                  <strong>{result.email}</strong>
                  <span className="text-muted ml-2 text-xs">{result.status}</span>
                </div>
              </div>
              <div className="mt-3 flex flex-wrap gap-2">
                {result.workspaces.map((workspace) => (
                  <button
                    type="button"
                    key={workspace.id}
                    onClick={() => void selectWorkspace(result, workspace.id)}
                    className={`cursor-pointer rounded-lg border px-3 py-2 text-left text-sm ${account?.id === result.id && workspaceId === workspace.id ? "border-brand bg-brand-soft text-brand" : "border-line"}`}
                  >
                    <strong className="block">{workspace.name}</strong>
                    <span className="text-muted text-xs">{workspace.roles.join(", ")}</span>
                  </button>
                ))}
              </div>
            </article>
          ))}
        </div>
      )}
      {account && (
        <div className="bg-brand-soft mt-5 rounded-xl px-4 py-3 text-sm">
          <strong>{account.email}</strong> · {selectedWorkspace?.name} ·{" "}
          {selectedWorkspace?.effectivePermissions.length ?? 0} quyền hiệu lực
        </div>
      )}
      <div className="mt-5 grid gap-3 md:grid-cols-2">
        {permissions
          .filter((permission) => permission.code !== "SYSTEM_MANAGE")
          .map((permission) => (
            <label
              key={permission.code}
              className={`flex items-center justify-between gap-3 rounded-xl border p-3 transition ${isEffective(permission.code) ? "border-brand bg-brand-soft/60" : "border-line"}`}
            >
              <span className="flex items-center gap-3 text-sm font-medium">
                <input
                  className="accent-brand size-4"
                  type="checkbox"
                  checked={isEffective(permission.code)}
                  readOnly
                  aria-label={`${permission.name}: ${isEffective(permission.code) ? "đang có quyền" : "chưa có quyền"}`}
                />
                <span>
                  {permission.name}
                  <small className="text-muted block">{permission.code}</small>
                </span>
              </span>
              <select
                value={effects[permission.code] ?? "DEFAULT"}
                onChange={(event) =>
                  setEffects((current) => ({
                    ...current,
                    [permission.code]: event.target.value as "DEFAULT" | "GRANT" | "DENY",
                  }))
                }
                className="border-line rounded-lg border px-2 py-1.5 text-sm"
              >
                <option value="DEFAULT">Theo role</option>
                <option value="GRANT">Cấp thêm</option>
                <option value="DENY">Từ chối</option>
              </select>
            </label>
          ))}
      </div>
      <button
        disabled={!account || !workspaceId}
        type="button"
        onClick={() => void save()}
        className="bg-brand text-paper mt-5 cursor-pointer rounded-xl px-5 py-2.5 font-semibold disabled:opacity-40"
      >
        Lưu override
      </button>
    </section>
  );
}

function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Đã có lỗi xảy ra. Vui lòng thử lại.";
}
