import { Dialog } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useId, useState, type ReactNode } from "react";
import type {
  AccountScope,
  DirectoryKind,
  PlatformAdminAction,
  PlatformAdminApi,
  TenantScope,
} from "./api";
import { ActionHistory } from "./ActionHistory";
import { StatusBadge, TypeBadge } from "./badges";
import {
  IconAlert,
  IconBuilding,
  IconLock,
  IconShield,
  IconSpinner,
  IconUnlock,
  IconUser,
} from "./icons";
import { LockDialog } from "./LockDialog";
import {
  accountStatusNames,
  actionTypeNames,
  formatDate,
  formatDay,
  isLockableWorkspaceType,
  membershipStatusNames,
  roleName,
  statusName,
  workspaceLockBlockedMessage,
  workspaceStatusNames,
} from "./presentation";
import { useLockAction, useScope, type Phase } from "./usePlatformAdmin";

export type ScopeTarget = { kind: DirectoryKind; id: string; label: string };

export function ScopePanel({
  api,
  target,
  currentAccountId,
  onClose,
  onChanged,
}: {
  api: PlatformAdminApi;
  target: ScopeTarget;
  currentAccountId?: string;
  onClose: () => void;
  onChanged: (action: PlatformAdminAction) => void;
}) {
  const lock = useLockAction(api);
  const [dialog, setDialog] = useState<{ lock: boolean } | null>(null);
  const [notice, setNotice] = useState("");
  const [revision, setRevision] = useState(0);
  const noun = target.kind === "accounts" ? "tài khoản" : "tenant";

  async function confirm(reason: string, reload: () => void) {
    if (!dialog) return;
    const action = await lock.run(target.kind, target.id, dialog.lock, reason);
    if (!action) return;
    setDialog(null);
    setNotice(dialog.lock ? `Đã khóa ${noun}.` : `Đã mở khóa ${noun}.`);
    setRevision((value) => value + 1);
    reload();
    onChanged(action);
  }
  const openDialog = (value: boolean) => {
    lock.reset();
    setNotice("");
    setDialog({ lock: value });
  };
  const shared = {
    api,
    target,
    currentAccountId,
    revision,
    notice,
    pending: lock.pending,
    onRequest: openDialog,
    renderDialog: (reload: () => void) => (
      <AnimatePresence>
        {dialog && (
          <LockDialog
            key={dialog.lock ? "lock" : "unlock"}
            kind={target.kind}
            lock={dialog.lock}
            targetLabel={target.label}
            pending={lock.pending}
            error={lock.error}
            fieldErrors={lock.fieldErrors}
            onCancel={() => setDialog(null)}
            onConfirm={(reason) => void confirm(reason, reload)}
          />
        )}
      </AnimatePresence>
    ),
  };
  return (
    <Dialog
      panel
      title={target.kind === "accounts" ? "Phạm vi tài khoản" : "Phạm vi tenant"}
      onClose={onClose}
      busy={lock.pending}
    >
      {target.kind === "accounts" ? <AccountBody {...shared} /> : <TenantBody {...shared} />}
    </Dialog>
  );
}

type BodyProps = {
  api: PlatformAdminApi;
  target: ScopeTarget;
  currentAccountId?: string;
  revision: number;
  notice: string;
  pending: boolean;
  onRequest: (lock: boolean) => void;
  renderDialog: (reload: () => void) => ReactNode;
};

function AccountBody({ api, target, currentAccountId, revision, notice, ...props }: BodyProps) {
  const { scope, phase, error, reload } = useScope<AccountScope>(api.accountScope, target.id);
  if (!scope) return <ScopeState phase={phase} error={error} onRetry={reload} />;
  const { summary } = scope;
  const self = summary.id === currentAccountId;
  const canLock = summary.status === "ACTIVE" && !self;
  const blocked = self
    ? "Bạn không thể tự khóa tài khoản của mình."
    : summary.status === "ACTIVE" || summary.status === "SUSPENDED"
      ? ""
      : "Chỉ khóa được tài khoản đang hoạt động.";
  const workspaces = new Map(
    scope.memberships.map((item) => [item.workspaceId, item.workspaceName]),
  );
  return (
    <>
      <Notice text={notice} />
      <SummaryCard
        icon={<IconUser className="size-5" />}
        title={summary.email}
        subtitle={summary.displayName ?? "Chưa đặt tên hiển thị"}
        badges={
          <>
            <StatusBadge status={summary.status}>{accountStatusNames[summary.status]}</StatusBadge>
            {scope.platformAdmin && (
              <span className="bg-ink text-paper inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-semibold">
                <IconShield className="size-3.5" /> Quản trị nền tảng
              </span>
            )}
          </>
        }
        facts={[
          ["Ngày tạo", formatDay(summary.createdAt)],
          ["Workspace hoạt động", String(summary.activeWorkspaceCount)],
        ]}
        latest={scope.latestAction}
      />
      <Section title="Thành viên trong workspace">
        {!scope.memberships.length ? (
          <p className="text-muted text-sm">Tài khoản chưa thuộc workspace nào.</p>
        ) : (
          <ul className="grid gap-2">
            {scope.memberships.map((item) => (
              <li
                key={`${item.workspaceId}-${item.role}`}
                className="border-line flex min-w-0 flex-wrap items-center gap-x-3 gap-y-2 rounded-xl border p-3 text-sm"
              >
                <span className="min-w-0 flex-1 basis-48">
                  <span className="block break-words font-semibold">{item.workspaceName}</span>
                  <span className="text-muted block text-xs">{roleName(item.role)}</span>
                </span>
                <TypeBadge type={item.workspaceType} />
                <StatusBadge status={item.workspaceStatus}>
                  Tenant: {workspaceStatusNames[item.workspaceStatus]}
                </StatusBadge>
                <StatusBadge status={item.membershipStatus}>
                  {membershipStatusNames[item.membershipStatus]}
                </StatusBadge>
              </li>
            ))}
          </ul>
        )}
      </Section>
      <Section title="Quyền hiệu lực">
        {!Object.keys(scope.effectivePermissionsByWorkspace).length ? (
          <p className="text-muted text-sm">Không có quyền hiệu lực.</p>
        ) : (
          <div className="grid gap-2">
            {Object.entries(scope.effectivePermissionsByWorkspace).map(([id, permissions]) => (
              <details key={id} className="border-line group rounded-xl border">
                <summary className="hover:bg-app focus-visible:ring-brand/30 flex cursor-pointer items-center justify-between gap-3 rounded-xl p-3 text-sm font-semibold outline-none focus-visible:ring-4">
                  <span className="min-w-0 break-words">{workspaces.get(id) ?? id}</span>
                  <span className="text-muted shrink-0 text-xs font-normal">
                    {permissions.length} quyền
                  </span>
                </summary>
                <ul className="flex flex-wrap gap-1.5 px-3 pb-3">
                  {[...permissions].sort().map((code) => (
                    <li
                      key={code}
                      className="bg-app text-ink break-all rounded-md px-2 py-1 font-mono text-xs"
                    >
                      {code}
                    </li>
                  ))}
                </ul>
              </details>
            ))}
          </div>
        )}
      </Section>
      <LockFooter
        noun="tài khoản"
        locked={summary.status === "SUSPENDED"}
        canLock={canLock}
        blocked={blocked}
        pending={props.pending}
        onRequest={props.onRequest}
      />
      <ActionHistory api={api} accountId={summary.id} revision={revision} />
      {props.renderDialog(reload)}
    </>
  );
}

function TenantBody({ api, target, revision, notice, ...props }: BodyProps) {
  const { scope, phase, error, reload } = useScope<TenantScope>(api.tenantScope, target.id);
  if (!scope) return <ScopeState phase={phase} error={error} onRetry={reload} />;
  const { summary } = scope;
  const lockable = isLockableWorkspaceType(summary.type);
  return (
    <>
      <Notice text={notice} />
      <SummaryCard
        icon={<IconBuilding className="size-5" />}
        title={summary.name}
        subtitle={summary.slug}
        badges={
          <>
            <TypeBadge type={summary.type} />
            <StatusBadge status={summary.status}>
              {workspaceStatusNames[summary.status]}
            </StatusBadge>
          </>
        }
        facts={[
          ["Ngày tạo", formatDay(summary.createdAt)],
          ["Thành viên hoạt động", String(summary.activeMemberCount)],
        ]}
        latest={scope.latestAction}
      />
      <div className="grid gap-x-6 md:grid-cols-2">
        <Section title="Thành viên theo vai trò">
          <CountList values={scope.memberCountsByRole} label={roleName} />
        </Section>
        <Section title="Thành viên theo trạng thái">
          <CountList values={scope.memberCountsByStatus} label={statusName} />
        </Section>
      </div>
      {summary.type === "ORGANIZATION" && (
        <Section title="Chủ sở hữu">
          {!scope.owners.length ? (
            <p className="text-muted text-sm">Chưa có chủ sở hữu đang hoạt động.</p>
          ) : (
            <ul className="grid gap-2">
              {scope.owners.map((owner) => (
                <li
                  key={owner.email}
                  className="border-line flex min-w-0 items-center gap-3 rounded-xl border p-3 text-sm"
                >
                  <IconUser className="text-muted size-4" />
                  <span className="min-w-0">
                    <span className="block break-words font-semibold">
                      {owner.displayName ?? owner.email}
                    </span>
                    {owner.displayName && (
                      <span className="text-muted block break-all text-xs">{owner.email}</span>
                    )}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Section>
      )}
      <LockFooter
        noun="tenant"
        locked={summary.status === "SUSPENDED"}
        canLock={lockable && summary.status === "ACTIVE"}
        blocked={lockable ? "" : workspaceLockBlockedMessage}
        pending={props.pending}
        onRequest={props.onRequest}
      />
      <ActionHistory api={api} workspaceId={summary.id} revision={revision} />
      {props.renderDialog(reload)}
    </>
  );
}

function ScopeState({
  phase,
  error,
  onRetry,
}: {
  phase: Phase;
  error: string;
  onRetry: () => void;
}) {
  if (phase === "forbidden") return <PermissionDenied />;
  if (phase === "error")
    return (
      <div role="alert" className="bg-danger-soft text-danger mt-4 rounded-xl p-4">
        <p className="flex items-start gap-2 font-semibold">
          <IconAlert className="mt-0.5" /> {error}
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
  return (
    <p role="status" className="text-muted mt-4 flex items-center gap-2">
      <IconSpinner /> Đang tải phạm vi…
    </p>
  );
}

export function PermissionDenied() {
  return (
    <div className="border-line bg-paper mt-4 grid justify-items-center gap-3 rounded-2xl border p-8 text-center">
      <span className="bg-danger-soft text-danger grid size-12 place-items-center rounded-2xl">
        <IconShield className="size-6" />
      </span>
      <p className="font-bold">Bạn không có quyền quản trị nền tảng</p>
      <p className="text-muted max-w-md text-sm">
        Chức năng này chỉ dành cho quản trị viên hệ thống có thành viên hoạt động trong workspace
        nền tảng.
      </p>
    </div>
  );
}

function Notice({ text }: { text: string }) {
  return (
    <p
      role="status"
      className={
        text ? "bg-success/10 text-success mb-4 rounded-xl p-3 text-sm font-semibold" : "sr-only"
      }
    >
      {text}
    </p>
  );
}

function SummaryCard({
  icon,
  title,
  subtitle,
  badges,
  facts,
  latest,
}: {
  icon: ReactNode;
  title: string;
  subtitle: string;
  badges: ReactNode;
  facts: [string, string][];
  latest: PlatformAdminAction | null;
}) {
  return (
    <section className="border-line bg-app/60 rounded-2xl border p-4 sm:p-5">
      <div className="flex min-w-0 items-start gap-3">
        <span className="bg-brand-soft text-brand grid size-10 shrink-0 place-items-center rounded-xl">
          {icon}
        </span>
        <div className="min-w-0 flex-1">
          <p className="break-all font-bold">{title}</p>
          <p className="text-muted break-words text-sm">{subtitle}</p>
          <div className="mt-2 flex flex-wrap gap-2">{badges}</div>
        </div>
      </div>
      <dl className="mt-4 grid grid-cols-2 gap-3 text-sm">
        {facts.map(([label, value]) => (
          <div key={label} className="bg-paper min-w-0 rounded-xl p-3">
            <dt className="text-muted text-xs">{label}</dt>
            <dd className="mt-0.5 font-semibold">{value}</dd>
          </div>
        ))}
      </dl>
      <div className="bg-paper mt-3 rounded-xl p-3 text-sm">
        <p className="text-muted text-xs font-semibold uppercase tracking-wide">
          Thao tác gần nhất
        </p>
        {latest ? (
          <>
            <p className="mt-1 font-semibold">{actionTypeNames[latest.actionType]}</p>
            <p className="mt-1 whitespace-pre-line break-words">Lý do: {latest.reason}</p>
            <p className="text-muted mt-1 break-words text-xs">
              {latest.actor.email} ·{" "}
              <time dateTime={latest.occurredAt}>{formatDate(latest.occurredAt)}</time>
            </p>
          </>
        ) : (
          <p className="text-muted mt-1">Chưa có thao tác khóa/mở khóa.</p>
        )}
      </div>
    </section>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="mt-6">
      <h3 className="mb-3 font-bold">{title}</h3>
      {children}
    </section>
  );
}

function CountList({
  values,
  label,
}: {
  values: Record<string, number>;
  label: (code: string) => string;
}) {
  const entries = Object.entries(values);
  if (!entries.length) return <p className="text-muted text-sm">Chưa có thành viên.</p>;
  return (
    <ul className="flex flex-wrap gap-2">
      {entries.map(([code, count]) => (
        <li
          key={code}
          className="border-line inline-flex items-center gap-2 rounded-full border px-3 py-1 text-sm"
        >
          {label(code)}
          <span className="bg-brand-soft text-brand rounded-full px-2 text-xs font-bold tabular-nums">
            {count}
          </span>
        </li>
      ))}
    </ul>
  );
}

function LockFooter({
  noun,
  locked,
  canLock,
  blocked,
  pending,
  onRequest,
}: {
  noun: string;
  locked: boolean;
  canLock: boolean;
  blocked: string;
  pending: boolean;
  onRequest: (lock: boolean) => void;
}) {
  const hintId = useId();
  const focus =
    "outline-none focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-solid";
  return (
    <div className="border-line mt-6 flex flex-wrap items-center gap-3 border-t pt-5">
      {locked ? (
        <button
          type="button"
          disabled={pending}
          onClick={() => onRequest(false)}
          className={`bg-brand focus-visible:outline-brand inline-flex cursor-pointer items-center gap-2 rounded-xl px-5 py-2.5 font-semibold text-white enabled:hover:brightness-95 enabled:active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-50 ${focus}`}
        >
          <IconUnlock /> Mở khóa {noun}
        </button>
      ) : (
        <button
          type="button"
          disabled={pending || !canLock}
          title={blocked || undefined}
          aria-describedby={blocked ? hintId : undefined}
          onClick={() => onRequest(true)}
          className={`bg-danger-soft text-danger focus-visible:outline-danger enabled:hover:bg-danger inline-flex cursor-pointer items-center gap-2 rounded-xl px-5 py-2.5 font-semibold enabled:hover:text-white enabled:active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-50 ${focus}`}
        >
          <IconLock /> Khóa {noun}
        </button>
      )}
      {blocked && !locked && (
        <p id={hintId} className="text-muted min-w-0 flex-1 basis-56 text-sm">
          {blocked}
        </p>
      )}
    </div>
  );
}
