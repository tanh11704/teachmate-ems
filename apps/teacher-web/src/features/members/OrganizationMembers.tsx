import { roleNames, formatDate, messageOf } from "./presentation";
import { MemberDirectory } from "./MemberDirectory";
import { useEffect, useState, type SyntheticEvent } from "react";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import { QuotaNotice } from "../subscription/QuotaNotice";
import { useEntitlement } from "../subscription/useEntitlement";
import {
  createInvitation,
  listInvitations,
  revokeInvitation,
  type Invitation,
  type InvitationRole,
  type IssuedInvitation,
} from "./api";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const statusNames = {
  PENDING: "Đang chờ",
  ACCEPTED: "Đã tham gia",
  REVOKED: "Đã thu hồi",
  EXPIRED: "Đã hết hạn",
};

export function OrganizationMembers() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const canManage = Boolean(
    session && workspace && hasPermission(session, "MEMBERSHIP_MANAGE", workspace.workspaceId),
  );
  const [invitations, setInvitations] = useState<Invitation[]>([]);
  const [issued, setIssued] = useState<IssuedInvitation | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [busyId, setBusyId] = useState("");
  const [error, setError] = useState("");
  const entitlement = useEntitlement(
    session,
    workspace?.workspaceType === "ORGANIZATION" ? workspace.workspaceId : undefined,
  );

  useEffect(() => {
    setInvitations([]);
    setIssued(null);
    setError("");
    if (!session || !workspace || workspace.workspaceType !== "ORGANIZATION") {
      setLoading(false);
      return;
    }
    setLoading(true);
    let active = true;
    void listInvitations(apiBaseUrl, session, workspace.workspaceId)
      .then((items) => active && setInvitations(items))
      .catch((reason: unknown) => active && setError(messageOf(reason)))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [session, workspace]);

  if (!session || !workspace) return null;
  if (workspace.workspaceType !== "ORGANIZATION") {
    return <EmptyOrganizationState />;
  }

  const owner = workspace.roles.includes("ORG_OWNER");
  const roles: InvitationRole[] = owner
    ? ["TEACHER", "REVIEWER", "ORG_MANAGER"]
    : ["TEACHER", "REVIEWER"];

  async function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    setSaving(true);
    setError("");
    try {
      const result = await createInvitation(
        apiBaseUrl,
        session!,
        workspace!.workspaceId,
        String(form.get("email") ?? ""),
        String(form.get("role") ?? "TEACHER") as InvitationRole,
      );
      setIssued(result);
      setInvitations((current) => [
        result.invitation,
        ...current.filter((item) => item.id !== result.invitation.id),
      ]);
      formElement.reset();
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setSaving(false);
    }
  }

  async function revoke(item: Invitation) {
    if (!window.confirm(`Thu hồi lời mời dành cho ${item.email}?`)) return;
    setBusyId(item.id);
    setError("");
    try {
      const revoked = await revokeInvitation(apiBaseUrl, session!, workspace!.workspaceId, item.id);
      setInvitations((current) =>
        current.map((currentItem) => (currentItem.id === revoked.id ? revoked : currentItem)),
      );
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusyId("");
    }
  }

  return (
    <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
      <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Organization access</p>
      <h1 className="font-display mt-3 text-3xl font-bold tracking-[-.04em] sm:text-4xl md:text-6xl">
        Thành viên & lời mời
      </h1>
      <p className="text-muted mt-4 max-w-2xl text-base sm:text-lg">
        Quản lý vai trò, trạng thái và lịch sử thành viên. Mỗi lời mời chỉ dùng một lần và hết hạn
        sau 7 ngày.
      </p>

      {canManage && <QuotaNotice quota={entitlement.quotaFor("TEACHER_SEATS")} />}
      {error && <Notice>{error}</Notice>}
      {issued && <IssuedCard issued={issued} onClose={() => setIssued(null)} />}

      <MemberDirectory
        key={workspace.workspaceId}
        session={session}
        workspace={workspace}
        canManage={canManage}
      />

      <div className="mt-10 grid items-start gap-6 xl:grid-cols-[.72fr_1.28fr]">
        {canManage ? (
          <form
            className="border-line bg-paper rounded-2xl border p-5 shadow-sm sm:p-7"
            onSubmit={submit}
          >
            <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">Lời mời mới</p>
            <h2 className="mt-2 text-2xl font-bold">Mời vào {workspace.workspaceName}</h2>
            <label className="mt-6 block text-sm font-semibold" htmlFor="invitation-email">
              Email người nhận
            </label>
            <input
              autoComplete="email"
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              id="invitation-email"
              maxLength={254}
              name="email"
              placeholder="giaovien@truong.edu.vn"
              required
              type="email"
            />
            <label className="mt-5 block text-sm font-semibold" htmlFor="invitation-role">
              Vai trò
            </label>
            <select
              className="border-line focus:border-brand mt-2 w-full cursor-pointer rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue="TEACHER"
              id="invitation-role"
              name="role"
            >
              {roles.map((role) => (
                <option key={role} value={role}>
                  {roleNames[role]}
                </option>
              ))}
            </select>
            <button
              className="bg-brand mt-7 w-full cursor-pointer rounded-xl px-5 py-3 font-semibold text-white transition hover:opacity-90 disabled:cursor-wait disabled:opacity-60"
              disabled={saving}
              type="submit"
            >
              {saving ? "Đang gửi lời mời…" : "Gửi lời mời"}
            </button>
          </form>
        ) : (
          <aside className="border-line bg-paper rounded-2xl border p-7 shadow-sm">
            <h2 className="text-xl font-bold">Bạn đang ở chế độ chỉ xem</h2>
            <p className="text-muted mt-2 text-sm leading-6">
              Chỉ chủ sở hữu hoặc quản lý được cấp quyền mới có thể gửi và thu hồi lời mời.
            </p>
          </aside>
        )}

        <section className="border-line bg-paper min-w-0 rounded-2xl border p-5 shadow-sm sm:p-7">
          <div className="flex items-center justify-between gap-4">
            <div>
              <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">Lịch sử</p>
              <h2 className="mt-2 text-2xl font-bold">Lời mời gần đây</h2>
            </div>
            <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-sm font-bold">
              {invitations.length}
            </span>
          </div>
          {loading ? (
            <p className="text-muted mt-8">Đang tải lời mời…</p>
          ) : invitations.length === 0 ? (
            <p className="text-muted mt-8 rounded-xl bg-slate-50 p-5 text-sm">
              Chưa có lời mời nào trong workspace này.
            </p>
          ) : (
            <div className="mt-6 grid gap-3">
              {invitations.map((item) => (
                <article
                  className="border-line flex flex-wrap items-center gap-4 rounded-xl border p-4"
                  key={item.id}
                >
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-semibold">{item.email}</p>
                    <p className="text-muted mt-1 text-sm">
                      {roleNames[item.role]} · hết hạn {formatDate(item.expiresAt)}
                    </p>
                  </div>
                  <StatusBadge status={item.status} />
                  {canManage && item.status === "PENDING" && (
                    <button
                      aria-label={`Thu hồi lời mời của ${item.email}`}
                      className="border-line text-muted grid size-10 cursor-pointer place-items-center rounded-full border transition hover:border-red-200 hover:bg-red-50 hover:text-red-700 disabled:opacity-50"
                      disabled={busyId === item.id}
                      onClick={() => void revoke(item)}
                      type="button"
                    >
                      <TrashIcon />
                    </button>
                  )}
                </article>
              ))}
            </div>
          )}
        </section>
      </div>
    </motion.section>
  );
}

function IssuedCard({ issued, onClose }: { issued: IssuedInvitation; onClose: () => void }) {
  return (
    <motion.aside
      animate={{ opacity: 1, y: 0 }}
      className="border-brand bg-brand-soft mt-7 rounded-2xl border p-6"
      initial={{ opacity: 0, y: 8 }}
    >
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="text-xl font-bold">Lời mời đã được tạo</h2>
          <p className="text-muted mt-1 text-sm">
            {issued.emailDelivered
              ? "Email đã được gửi. Bạn cũng có thể chia sẻ mã hoặc link bên dưới."
              : "SMTP đang tắt. Hãy chia sẻ mã hoặc link bên dưới cho người nhận."}
          </p>
        </div>
        <button
          aria-label="Đóng"
          className="cursor-pointer text-xl"
          onClick={onClose}
          type="button"
        >
          ×
        </button>
      </div>
      <div className="mt-5 grid gap-3 md:grid-cols-[180px_1fr]">
        <CopyValue label="Mã tham gia" value={issued.code} mono />
        <CopyValue label="Link nhận lời" value={issued.acceptUrl} />
      </div>
    </motion.aside>
  );
}

function CopyValue({
  label,
  value,
  mono = false,
}: {
  label: string;
  value: string;
  mono?: boolean;
}) {
  const [copied, setCopied] = useState(false);
  return (
    <button
      className="border-brand/30 bg-paper min-w-0 cursor-pointer rounded-xl border p-4 text-left"
      onClick={() => {
        void navigator.clipboard.writeText(value).then(() => {
          setCopied(true);
          window.setTimeout(() => setCopied(false), 1500);
        });
      }}
      type="button"
    >
      <span className="text-muted block text-xs font-semibold uppercase tracking-wide">
        {label}
      </span>
      <span
        className={`mt-1 block truncate font-semibold ${mono ? "font-mono tracking-wider" : ""}`}
      >
        {copied ? "Đã sao chép" : value}
      </span>
    </button>
  );
}

function StatusBadge({ status }: { status: Invitation["status"] }) {
  const tone =
    status === "ACCEPTED"
      ? "bg-emerald-50 text-emerald-700"
      : status === "PENDING"
        ? "bg-amber-50 text-amber-700"
        : "bg-slate-100 text-slate-500";
  return (
    <span className={`rounded-full px-3 py-1 text-xs font-bold ${tone}`}>
      {statusNames[status]}
    </span>
  );
}

function TrashIcon() {
  return (
    <svg aria-hidden="true" className="size-5" fill="none" viewBox="0 0 24 24">
      <path
        d="M4 7h16m-10 4v6m4-6v6M9 7l1-3h4l1 3m3 0-1 13H7L6 7"
        stroke="currentColor"
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeWidth="1.8"
      />
    </svg>
  );
}

function EmptyOrganizationState() {
  return (
    <section className="border-line bg-paper rounded-2xl border p-8 shadow-sm">
      <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">Thành viên</p>
      <h1 className="mt-3 text-3xl font-bold">Hãy chọn workspace tổ chức</h1>
      <p className="text-muted mt-3 max-w-xl">
        Lời mời thành viên chỉ áp dụng cho trường học hoặc trung tâm, không áp dụng cho workspace cá
        nhân.
      </p>
    </section>
  );
}

function Notice({ children }: { children: string }) {
  return (
    <p className="mt-6 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
      {children}
    </p>
  );
}
