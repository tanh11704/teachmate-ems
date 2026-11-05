import { motion } from "framer-motion";
import { useEffect, useState } from "react";
import {
  createRole,
  getRolePermissions,
  listPermissions,
  listRoles,
  saveRolePermissions,
  type PermissionDefinition,
  type Portal,
  type RoleDefinition,
} from "./api";

export function RoleManager({ token }: { token: string }) {
  const [roles, setRoles] = useState<RoleDefinition[]>([]);
  const [permissions, setPermissions] = useState<PermissionDefinition[]>([]);
  const [selected, setSelected] = useState("");
  const [assigned, setAssigned] = useState<string[]>([]);
  const [notice, setNotice] = useState("");
  const [loadingPermissions, setLoadingPermissions] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    void Promise.all([listRoles(token), listPermissions(token)])
      .then(([nextRoles, nextPermissions]) => {
        setRoles(nextRoles);
        setPermissions(nextPermissions);
        setSelected(nextRoles[0]?.code ?? "");
      })
      .catch((reason: unknown) => setError(messageOf(reason)));
  }, [token]);
  useEffect(() => {
    if (!selected) return;
    setLoadingPermissions(true);
    setError("");
    void getRolePermissions(token, selected)
      .then((value) => setAssigned(value.permissions))
      .catch((reason: unknown) => {
        setAssigned([]);
        setError(messageOf(reason));
      })
      .finally(() => setLoadingPermissions(false));
  }, [selected, token]);

  async function save() {
    setError("");
    try {
      const result = await saveRolePermissions(token, selected, assigned);
      setAssigned(result.permissions);
      setNotice("Đã lưu quyền cho role.");
    } catch (reason) {
      setError(messageOf(reason));
    }
  }

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setError("");
    try {
      const created = await createRole(token, {
        code: String(form.get("code")),
        name: String(form.get("name")),
        description: String(form.get("description")),
        portal: String(form.get("portal")) as Portal,
        permissions: [],
      });
      setRoles((current) => [...current, created]);
      setSelected(created.code);
      event.currentTarget.reset();
    } catch (reason) {
      setError(messageOf(reason));
    }
  }

  return (
    <div className="grid gap-6 xl:grid-cols-[320px_1fr]">
      <motion.aside
        className="border-line bg-paper rounded-2xl border p-5"
        initial={{ opacity: 0, x: -16 }}
        animate={{ opacity: 1, x: 0 }}
      >
        <p className="text-muted text-xs font-bold uppercase tracking-[.16em]">Role catalog</p>
        <div className="mt-4 grid gap-2">
          {roles.map((role) => (
            <button
              type="button"
              key={role.code}
              onClick={() => setSelected(role.code)}
              className={`cursor-pointer rounded-xl border px-4 py-3 text-left ${selected === role.code ? "border-brand bg-brand-soft text-brand" : "border-line bg-paper text-ink"}`}
            >
              <strong className="block">{role.name}</strong>
              <span className="text-muted text-xs">
                {role.code} · {role.portal}
              </span>
            </button>
          ))}
        </div>
        <form
          className="border-line mt-6 grid gap-3 border-t pt-5"
          onSubmit={(event) => void submit(event)}
        >
          <strong>Tạo role mới</strong>
          <input
            required
            name="code"
            pattern="[A-Z][A-Z0-9_]+"
            placeholder="Mã role"
            className="border-line rounded-xl border px-3 py-2"
          />
          <input
            required
            name="name"
            placeholder="Tên hiển thị"
            className="border-line rounded-xl border px-3 py-2"
          />
          <input
            name="description"
            placeholder="Mô tả"
            className="border-line rounded-xl border px-3 py-2"
          />
          <select name="portal" className="border-line rounded-xl border px-3 py-2">
            {["EDUCATOR", "STUDENT", "PARENT", "ADMIN"].map((portal) => (
              <option key={portal}>{portal}</option>
            ))}
          </select>
          <button className="bg-ink text-paper cursor-pointer rounded-xl px-4 py-2 font-semibold">
            Tạo role
          </button>
        </form>
      </motion.aside>
      <motion.section
        className="border-line bg-paper rounded-2xl border p-6"
        initial={{ opacity: 0, y: 16 }}
        animate={{ opacity: 1, y: 0 }}
      >
        <div className="flex items-center justify-between gap-4">
          <div>
            <p className="text-brand text-xs font-bold uppercase tracking-[.16em]">
              Permission matrix
            </p>
            <h2 className="mt-1 text-2xl font-bold">{selected || "Chọn một role"}</h2>
            <p className="text-muted mt-1 text-sm">
              {loadingPermissions ? "Đang tải quyền…" : `${assigned.length} quyền đang được gán`}
            </p>
          </div>
          <button
            disabled={!selected}
            onClick={() => void save()}
            className="bg-brand text-paper cursor-pointer rounded-xl px-5 py-2.5 font-semibold disabled:opacity-40"
          >
            Lưu thay đổi
          </button>
        </div>
        {notice && (
          <p className="mt-4 rounded-xl bg-emerald-50 px-4 py-3 text-sm text-emerald-700">
            {notice}
          </p>
        )}
        {error && (
          <p className="mt-4 rounded-xl bg-red-50 px-4 py-3 text-sm text-red-700">{error}</p>
        )}
        <div className="mt-6 grid gap-3 md:grid-cols-2">
          {permissions.map((permission) => (
            <label
              key={permission.code}
              className={`flex cursor-pointer gap-3 rounded-xl border p-4 transition ${assigned.includes(permission.code) ? "border-brand bg-brand-soft/60" : "border-line hover:border-brand/40"}`}
            >
              <input
                type="checkbox"
                className="accent-brand mt-1 size-4"
                disabled={loadingPermissions}
                checked={assigned.includes(permission.code)}
                onChange={(event) =>
                  setAssigned((current) =>
                    event.target.checked
                      ? [...current, permission.code]
                      : current.filter((code) => code !== permission.code),
                  )
                }
              />
              <span>
                <strong className="block text-sm">{permission.name}</strong>
                <span className="text-muted text-xs">{permission.code}</span>
                <span className="text-muted mt-1 block text-sm">{permission.description}</span>
              </span>
            </label>
          ))}
        </div>
      </motion.section>
    </div>
  );
}

function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Đã có lỗi xảy ra. Vui lòng thử lại.";
}
