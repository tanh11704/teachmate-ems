import type { AccessControlAuditEvent } from "../rbac/api";
import { changeTypeNames, formatDate, snapshotValueLabel } from "./presentation";
import { useAuditEvents } from "./useAuditEvents";

const buttonClass =
  "bg-brand text-paper focus-visible:outline-brand w-full cursor-pointer rounded-xl px-4 py-2.5 font-semibold transition enabled:hover:bg-brand/90 enabled:active:scale-[0.98] motion-reduce:transition-none disabled:cursor-not-allowed focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 disabled:opacity-40 sm:w-auto";

export function AuditLog({ token }: { token: string }) {
  const audit = useAuditEvents(token);
  return (
    <section
      aria-label="Nhật ký thay đổi quyền"
      className="border-line bg-paper rounded-2xl border p-5 sm:p-7"
    >
      <form
        onSubmit={(event) => {
          event.preventDefault();
          audit.applyFilters();
        }}
        className="grid gap-3 sm:flex sm:items-end"
      >
        <label className="grid gap-2 text-sm font-semibold sm:min-w-60">
          Vai trò
          <select
            aria-describedby={audit.rolesError ? "audit-roles-error" : undefined}
            value={audit.roleCode}
            onChange={(event) => audit.setRoleCode(event.target.value)}
            className="border-line bg-paper focus-visible:outline-brand w-full rounded-xl border px-3 py-2.5 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
          >
            <option value="">Tất cả vai trò</option>
            {audit.roles.map((role) => (
              <option key={role.code} value={role.code}>
                {role.name} ({role.code})
              </option>
            ))}
          </select>
        </label>
        <button type="submit" disabled={audit.loading || audit.loadingMore} className={buttonClass}>
          {audit.loading ? "Đang tải…" : "Lọc nhật ký"}
        </button>
      </form>
      {audit.rolesError && (
        <p id="audit-roles-error" role="alert" className="text-danger mt-2 text-sm">
          {audit.rolesError}
        </p>
      )}
      {audit.forbidden ? (
        <p role="alert" className="bg-danger-soft text-danger mt-5 rounded-xl p-4">
          Bạn không có quyền xem nhật ký quyền.
        </p>
      ) : (
        <>
          {audit.loading && (
            <p role="status" className="text-muted mt-5">
              Đang tải nhật ký…
            </p>
          )}
          {audit.error && (
            <p role="alert" className="bg-danger-soft text-danger mt-5 rounded-xl p-4">
              {audit.error}
            </p>
          )}
          {!audit.loading && !audit.error && audit.items.length === 0 && (
            <p className="text-muted mt-5">Chưa có thay đổi quyền nào.</p>
          )}
          <div className="mt-5 grid gap-4">
            {audit.items.map((item) => (
              <AuditEvent key={item.id} item={item} />
            ))}
          </div>
          {audit.loadMoreError && (
            <p
              id="audit-load-more-error"
              role="alert"
              className="bg-danger-soft text-danger mt-5 rounded-xl p-4"
            >
              {audit.loadMoreError}
            </p>
          )}
          {audit.hasMore && (
            <button
              type="button"
              disabled={audit.loadingMore || audit.loading}
              aria-describedby={audit.loadMoreError ? "audit-load-more-error" : undefined}
              onClick={() => void audit.loadMore()}
              className={`${buttonClass} mt-5`}
            >
              {audit.loadingMore ? "Đang tải…" : "Tải thêm"}
            </button>
          )}
        </>
      )}
    </section>
  );
}

function AuditEvent({ item }: { item: AccessControlAuditEvent }) {
  return (
    <article className="border-line min-w-0 rounded-xl border p-4 md:grid md:grid-cols-[220px_1fr] md:gap-6">
      <div className="min-w-0 text-sm">
        <time dateTime={item.changedAt} className="text-muted">
          {formatDate(item.changedAt)}
        </time>
        <p className="mt-2 break-words font-semibold">
          {item.actorEmail ?? "Tài khoản không còn khả dụng"}
        </p>
      </div>
      <div className="mt-4 min-w-0 md:mt-0">
        <h2 className="font-semibold">{changeTypeNames[item.changeType]}</h2>
        <p className="text-muted mt-1 break-words text-sm">
          {item.roleCode ??
            `${item.targetEmail ?? "Tài khoản không còn khả dụng"} · ${item.workspaceName ?? "Workspace không còn khả dụng"}`}
        </p>
        <div className="mt-3 grid gap-2 text-sm">
          {(["name", "description", "portal"] as const).map((field) => {
            const previous = item.previousValue?.[field];
            const updated = item.newValue[field];
            if (previous === updated || (previous == null && updated == null)) return null;
            return (
              <p key={field} className="break-words">
                <span className="font-semibold">
                  {{ name: "Tên", description: "Mô tả", portal: "Cổng" }[field]}:{" "}
                </span>
                {snapshotValueLabel(field, previous)} → {snapshotValueLabel(field, updated)}
              </p>
            );
          })}
          {(["permissions", "grants", "denies"] as const).map((field) => {
            const previous = item.previousValue?.[field] ?? [];
            const updated = item.newValue[field] ?? [];
            const added = updated.filter((value) => !previous.includes(value));
            const removed = previous.filter((value) => !updated.includes(value));
            if (!added.length && !removed.length) return null;
            return (
              <div key={field}>
                <p className="text-muted font-semibold">
                  {
                    { permissions: "Quyền", grants: "Quyền cấp thêm", denies: "Quyền từ chối" }[
                      field
                    ]
                  }
                </p>
                <ul className="mt-1 grid gap-1">
                  {added.map((value) => (
                    <li key={`+${value}`} className="text-brand break-words">
                      + {value}
                    </li>
                  ))}
                  {removed.map((value) => (
                    <li key={`-${value}`} className="text-danger break-words">
                      − {value}
                    </li>
                  ))}
                </ul>
              </div>
            );
          })}
        </div>
      </div>
    </article>
  );
}
