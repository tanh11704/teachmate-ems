import { ActiveIndicator } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useCallback, useId, useMemo, useState, type ReactNode } from "react";
import {
  platformAdminApi,
  type AccountSearch,
  type AdminAccountSummary,
  type AdminTenantSummary,
  type DirectoryKind,
  type PlatformAdminAction,
  type TenantSearch,
} from "./api";
import { StatusBadge, TypeBadge } from "./badges";
import { IconAlert, IconBuilding, IconSearch, IconSpinner, IconUser } from "./icons";
import {
  accountStatusNames,
  formatDay,
  workspaceStatusNames,
  workspaceTypeNames,
} from "./presentation";
import { PermissionDenied, ScopePanel, type ScopeTarget } from "./ScopePanel";
import { useDirectorySearch } from "./usePlatformAdmin";

const tabs: [DirectoryKind, string, ReactNode][] = [
  ["accounts", "Tài khoản", <IconUser key="u" />],
  ["tenants", "Tenant", <IconBuilding key="b" />],
];

export function PlatformAdminPage({
  token,
  currentAccountId,
}: {
  token: string;
  currentAccountId?: string;
}) {
  const api = useMemo(() => platformAdminApi(token), [token]);
  const [tab, setTab] = useState<DirectoryKind>("accounts");
  const [target, setTarget] = useState<ScopeTarget | null>(null);
  const searchAccounts = useCallback(
    (filters: Record<string, string | number>) => api.searchAccounts(filters as AccountSearch),
    [api],
  );
  const searchTenants = useCallback(
    (filters: Record<string, string | number>) => api.searchTenants(filters as TenantSearch),
    [api],
  );
  const accounts = useDirectorySearch<AdminAccountSummary>(searchAccounts, { q: "", status: "" });
  const tenants = useDirectorySearch<AdminTenantSummary>(searchTenants, {
    q: "",
    type: "",
    status: "",
  });
  const baseId = useId();
  const changed = (action: PlatformAdminAction) => {
    if (action.targetAccountId) accounts.patch(action.targetAccountId, action.newStatus);
    if (action.targetWorkspaceId) tenants.patch(action.targetWorkspaceId, action.newStatus);
  };

  return (
    <>
      <header className="mb-7">
        <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Platform</p>
        <h1 className="font-display mt-1 text-3xl font-bold">Tenant &amp; tài khoản</h1>
        <p className="text-muted mt-2 max-w-2xl">
          Tìm tài khoản hoặc tenant, xem phạm vi truy cập và khóa / mở khóa khi xử lý sự cố. Mọi
          thao tác ghi đều cần lý do và được lưu vào nhật ký quản trị.
        </p>
      </header>
      <div role="tablist" aria-label="Loại đối tượng" className="mb-5 flex flex-wrap gap-2">
        {tabs.map(([kind, label, icon]) => {
          const selected = tab === kind;
          return (
            <button
              key={kind}
              type="button"
              role="tab"
              id={`${baseId}-tab-${kind}`}
              aria-selected={selected}
              aria-controls={`${baseId}-panel-${kind}`}
              tabIndex={selected ? 0 : -1}
              onClick={() => setTab(kind)}
              onKeyDown={(event) => {
                if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
                const next = kind === "accounts" ? "tenants" : "accounts";
                setTab(next);
                document.getElementById(`${baseId}-tab-${next}`)?.focus();
              }}
              className={`focus-visible:ring-brand/30 relative isolate inline-flex cursor-pointer items-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold outline-none focus-visible:ring-4 active:scale-[0.98] ${selected ? "text-brand" : "text-muted hover:bg-paper hover:text-ink"}`}
            >
              {selected && <ActiveIndicator layoutId="platform-admin-tab" />}
              {icon}
              {label}
            </button>
          );
        })}
      </div>
      <section
        role="tabpanel"
        id={`${baseId}-panel-accounts`}
        aria-labelledby={`${baseId}-tab-accounts`}
        hidden={tab !== "accounts"}
      >
        <SearchCard
          search={accounts}
          queryLabel="Email hoặc tên hiển thị"
          placeholder="vd. an.nguyen@example.test"
          selects={[
            {
              key: "status",
              label: "Trạng thái",
              options: Object.entries(accountStatusNames),
            },
          ]}
        >
          <ResultList
            phase={accounts.phase}
            error={accounts.error}
            onRetry={accounts.retry}
            count={accounts.items.length}
            headers={["Tài khoản", "Trạng thái", "Workspace hoạt động", "Ngày tạo"]}
            caption="Kết quả tìm tài khoản"
            rows={accounts.items.map((item) => ({
              id: item.id,
              label: item.email,
              title: item.email,
              subtitle: item.displayName ?? "Chưa đặt tên hiển thị",
              cells: [
                <StatusBadge key="s" status={item.status}>
                  {accountStatusNames[item.status]}
                </StatusBadge>,
                <span key="w" className="tabular-nums">
                  {item.activeWorkspaceCount}
                </span>,
                formatDay(item.createdAt),
              ],
            }))}
            onOpen={(id, label) => setTarget({ kind: "accounts", id, label })}
          />
        </SearchCard>
      </section>
      <section
        role="tabpanel"
        id={`${baseId}-panel-tenants`}
        aria-labelledby={`${baseId}-tab-tenants`}
        hidden={tab !== "tenants"}
      >
        <SearchCard
          search={tenants}
          queryLabel="Tên hoặc slug"
          placeholder="vd. trung-tam-anh-ngu"
          selects={[
            { key: "type", label: "Loại", options: Object.entries(workspaceTypeNames) },
            { key: "status", label: "Trạng thái", options: Object.entries(workspaceStatusNames) },
          ]}
        >
          <ResultList
            phase={tenants.phase}
            error={tenants.error}
            onRetry={tenants.retry}
            count={tenants.items.length}
            headers={["Tenant", "Loại", "Trạng thái", "Thành viên", "Ngày tạo"]}
            caption="Kết quả tìm tenant"
            rows={tenants.items.map((item) => ({
              id: item.id,
              label: item.name,
              title: item.name,
              subtitle: item.slug,
              cells: [
                <TypeBadge key="t" type={item.type} />,
                <StatusBadge key="s" status={item.status}>
                  {workspaceStatusNames[item.status]}
                </StatusBadge>,
                <span key="m" className="tabular-nums">
                  {item.activeMemberCount}
                </span>,
                formatDay(item.createdAt),
              ],
            }))}
            onOpen={(id, label) => setTarget({ kind: "tenants", id, label })}
          />
        </SearchCard>
      </section>
      <AnimatePresence>
        {target && (
          <ScopePanel
            key={`${target.kind}-${target.id}`}
            api={api}
            target={target}
            currentAccountId={currentAccountId}
            onClose={() => setTarget(null)}
            onChanged={changed}
          />
        )}
      </AnimatePresence>
    </>
  );
}

type Search = ReturnType<typeof useDirectorySearch>;

function SearchCard({
  search,
  queryLabel,
  placeholder,
  selects,
  children,
}: {
  search: Pick<Search, "draft" | "update" | "submit" | "phase" | "fieldError">;
  queryLabel: string;
  placeholder: string;
  selects: { key: string; label: string; options: [string, string][] }[];
  children: ReactNode;
}) {
  const id = useId();
  const loading = search.phase === "loading";
  const columns =
    selects.length > 1
      ? "md:grid-cols-[minmax(0,1fr)_minmax(0,180px)_minmax(0,180px)_auto]"
      : "md:grid-cols-[minmax(0,1fr)_minmax(0,200px)_auto]";
  const field =
    "border-line bg-paper focus-visible:border-brand focus-visible:ring-brand/30 w-full min-w-0 rounded-xl border px-3 py-2.5 outline-none focus-visible:ring-4";
  return (
    <div className="border-line bg-paper rounded-2xl border p-4 sm:p-6">
      <form
        role="search"
        className={`grid items-end gap-3 ${columns}`}
        onSubmit={(event) => {
          event.preventDefault();
          search.submit();
        }}
      >
        <div className="grid min-w-0 gap-1.5">
          <label htmlFor={`${id}-q`} className="text-sm font-semibold">
            {queryLabel}
          </label>
          <div className="relative min-w-0">
            <IconSearch className="text-muted pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2" />
            <input
              id={`${id}-q`}
              type="search"
              value={search.draft.q ?? ""}
              placeholder={placeholder}
              maxLength={254}
              aria-invalid={search.fieldError ? true : undefined}
              aria-describedby={`${id}-hint`}
              onChange={(event) => search.update("q", event.target.value)}
              className={`${field} pl-9`}
            />
          </div>
        </div>
        {selects.map((select) => (
          <div key={select.key} className="grid min-w-0 gap-1.5">
            <label htmlFor={`${id}-${select.key}`} className="text-sm font-semibold">
              {select.label}
            </label>
            <select
              id={`${id}-${select.key}`}
              value={search.draft[select.key] ?? ""}
              onChange={(event) => search.update(select.key, event.target.value)}
              className={`${field} cursor-pointer`}
            >
              <option value="">Tất cả</option>
              {select.options.map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </div>
        ))}
        <button
          type="submit"
          disabled={loading}
          className="bg-ink text-paper focus-visible:ring-brand/40 inline-flex cursor-pointer items-center justify-center gap-2 rounded-xl px-5 py-2.5 font-semibold outline-none focus-visible:ring-4 focus-visible:ring-offset-2 enabled:hover:opacity-90 enabled:active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-40"
        >
          {loading ? <IconSpinner /> : <IconSearch />}
          {loading ? "Đang tìm…" : "Tìm kiếm"}
        </button>
      </form>
      <p
        id={`${id}-hint`}
        className={`mt-2 text-xs ${search.fieldError ? "text-danger font-semibold" : "text-muted"}`}
      >
        {search.fieldError || "Nhập ít nhất 2 ký tự hoặc chọn một bộ lọc. Tối đa 20 kết quả."}
      </p>
      <div className="mt-5">{children}</div>
    </div>
  );
}

type Row = { id: string; label: string; title: string; subtitle: string; cells: ReactNode[] };

function ResultList({
  phase,
  error,
  onRetry,
  count,
  headers,
  caption,
  rows,
  onOpen,
}: {
  phase: Search["phase"];
  error: string;
  onRetry: () => void;
  count: number;
  headers: string[];
  caption: string;
  rows: Row[];
  onOpen: (id: string, label: string) => void;
}) {
  if (phase === "idle")
    return (
      <EmptyState
        icon={<IconSearch className="size-6" />}
        title="Bắt đầu tìm kiếm"
        text="Kết quả sẽ hiển thị tại đây."
      />
    );
  if (phase === "loading")
    return (
      <p role="status" className="text-muted flex items-center gap-2 py-6">
        <IconSpinner /> Đang tìm kiếm…
      </p>
    );
  if (phase === "forbidden") return <PermissionDenied />;
  if (phase === "error")
    return (
      <div role="alert" className="bg-danger-soft text-danger rounded-xl p-4">
        <p className="flex items-start gap-2 font-semibold">
          <IconAlert className="mt-0.5" /> <span className="min-w-0 break-words">{error}</span>
        </p>
        <button
          type="button"
          onClick={onRetry}
          className="border-danger/30 hover:bg-paper focus-visible:ring-danger/30 mt-3 cursor-pointer rounded-xl border px-4 py-2 text-sm font-semibold outline-none focus-visible:ring-4"
        >
          Thử lại
        </button>
      </div>
    );
  if (!count)
    return (
      <EmptyState
        icon={<IconSearch className="size-6" />}
        title="Không tìm thấy kết quả"
        text="Thử từ khóa khác hoặc bỏ bớt bộ lọc."
      />
    );
  const action = (row: Row) => (
    <button
      type="button"
      onClick={() => onOpen(row.id, row.label)}
      aria-label={`Xem phạm vi ${row.label}`}
      className="border-line text-ink hover:border-brand hover:text-brand focus-visible:ring-brand/30 inline-flex cursor-pointer items-center justify-center whitespace-nowrap rounded-xl border px-3 py-2 text-sm font-semibold outline-none focus-visible:ring-4 active:scale-[0.98]"
    >
      Xem phạm vi
    </button>
  );
  return (
    <>
      <p className="text-muted mb-3 text-sm" aria-live="polite">
        {count} kết quả
      </p>
      <div className="border-line hidden overflow-x-auto rounded-xl border md:block">
        <table className="w-full text-left text-sm">
          <caption className="sr-only">{caption}</caption>
          <thead className="bg-app text-muted text-xs uppercase tracking-wide">
            <tr>
              {headers.map((label) => (
                <th key={label} scope="col" className="px-4 py-3 font-semibold">
                  {label}
                </th>
              ))}
              <th scope="col" className="px-4 py-3">
                <span className="sr-only">Thao tác</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.id} className="border-line hover:bg-app/60 border-t">
                <td className="max-w-xs px-4 py-3">
                  <span className="block break-all font-semibold">{row.title}</span>
                  <span className="text-muted block break-words text-xs">{row.subtitle}</span>
                </td>
                {row.cells.map((cell, index) => (
                  <td key={index} className="whitespace-nowrap px-4 py-3">
                    {cell}
                  </td>
                ))}
                <td className="px-4 py-3 text-right">{action(row)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <ul className="grid gap-3 md:hidden">
        {rows.map((row) => (
          <li key={row.id} className="border-line min-w-0 rounded-xl border p-4">
            <p className="break-all font-semibold">{row.title}</p>
            <p className="text-muted break-words text-xs">{row.subtitle}</p>
            <dl className="mt-3 grid grid-cols-2 gap-x-3 gap-y-2 text-sm">
              {row.cells.map((cell, index) => (
                <div key={index} className="min-w-0">
                  <dt className="text-muted text-xs">{headers[index + 1]}</dt>
                  <dd className="mt-0.5">{cell}</dd>
                </div>
              ))}
            </dl>
            <div className="mt-3 grid">{action(row)}</div>
          </li>
        ))}
      </ul>
    </>
  );
}

function EmptyState({ icon, title, text }: { icon: ReactNode; title: string; text: string }) {
  return (
    <div className="border-line grid justify-items-center gap-2 rounded-xl border border-dashed p-8 text-center">
      <span className="bg-brand-soft text-brand grid size-12 place-items-center rounded-2xl">
        {icon}
      </span>
      <p className="font-bold">{title}</p>
      <p className="text-muted text-sm">{text}</p>
    </div>
  );
}
