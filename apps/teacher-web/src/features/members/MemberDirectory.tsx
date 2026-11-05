import { AnimatePresence } from "framer-motion";
import { Dialog } from "@teachmate/ui";
import type { LoginSession, Membership } from "@teachmate/auth";
import type { InvitationRole, OrganizationMember } from "./api";
import { formatDate, roleNames } from "./presentation";
import { useMemberDirectory, useMemberAction, type MemberAction } from "./useMemberDirectory";

const statusNames = {
  INVITED: "Đã được mời",
  ACTIVE: "Đang hoạt động",
  SUSPENDED: "Đã đình chỉ",
  LEFT: "Đã rời tổ chức",
};

export function MemberDirectory({
  session,
  workspace,
  canManage,
}: {
  session: LoginSession;
  workspace: Membership;
  canManage: boolean;
}) {
  const { members, setMembers, loading, error, action, setAction } = useMemberDirectory(
    session,
    workspace.workspaceId,
  );
  const owner = workspace.roles.includes("ORG_OWNER");
  const roles: InvitationRole[] = owner
    ? ["TEACHER", "REVIEWER", "ORG_MANAGER"]
    : ["TEACHER", "REVIEWER"];
  function manageable(member: OrganizationMember) {
    return (
      canManage &&
      member.accountId !== session.user.id &&
      (roles.includes(member.role as InvitationRole) || (owner && member.role === "ORG_OWNER"))
    );
  }
  return (
    <section
      className="border-line bg-paper mt-8 rounded-2xl border p-5 sm:p-7"
      aria-label="Danh sách thành viên"
    >
      <h2 className="text-2xl font-bold">Thành viên hiện tại</h2>
      {!canManage && <p className="text-muted mt-2 text-sm">Bạn đang ở chế độ chỉ xem.</p>}
      {error && <Notice>{error}</Notice>}
      {loading ? (
        <p className="text-muted mt-6" role="status">
          Đang tải thành viên…
        </p>
      ) : !error && members.length === 0 ? (
        <p className="text-muted mt-6">Chưa có thành viên</p>
      ) : (
        <div className="mt-6 grid gap-3">
          {members.map((member) => (
            <article
              key={member.membershipId}
              className="border-line flex flex-wrap items-center gap-4 rounded-xl border p-4"
            >
              <div className="min-w-0 flex-1">
                <p className="break-words font-semibold">{member.displayName || member.email}</p>
                <p className="text-muted break-words text-sm">
                  {member.email} · {roleNames[member.role] ?? member.role}
                </p>
              </div>
              <span
                className={`rounded-full px-3 py-1 text-xs font-bold ${member.status === "ACTIVE" ? "bg-brand-soft text-brand" : "bg-app text-muted"}`}
              >
                {statusNames[member.status]}
              </span>
              <div className="flex flex-wrap gap-3">
                {manageable(member) && (
                  <>
                    <button
                      type="button"
                      className="text-brand rounded-md px-2 py-1 text-sm font-semibold disabled:opacity-50"
                      disabled={member.status !== "ACTIVE"}
                      onClick={() => setAction({ member, kind: "role" })}
                    >
                      Đổi vai trò
                    </button>
                    {(member.status === "ACTIVE" || member.status === "SUSPENDED") && (
                      <button
                        type="button"
                        className={`rounded-md px-2 py-1 text-sm font-semibold ${member.status === "ACTIVE" ? "text-danger" : "text-brand"}`}
                        onClick={() => setAction({ member, kind: "status" })}
                      >
                        {member.status === "ACTIVE" ? "Đình chỉ" : "Kích hoạt lại"}
                      </button>
                    )}
                  </>
                )}
                <button
                  type="button"
                  className="text-muted rounded-md px-2 py-1 text-sm font-semibold"
                  onClick={() => setAction({ member, kind: "history" })}
                >
                  Lịch sử<span className="sr-only"> của {member.email}</span>
                </button>
              </div>
            </article>
          ))}
        </div>
      )}
      <AnimatePresence>
        {action && (
          <MemberActionDialog
            key={`${action.member.membershipId}-${action.kind}`}
            action={action}
            roles={roles}
            session={session}
            workspaceId={workspace.workspaceId}
            onClose={() => setAction(null)}
            onSaved={(saved) => {
              setMembers((current) =>
                current.map((member) =>
                  member.membershipId === saved.membershipId ? saved : member,
                ),
              );
              setAction(null);
            }}
          />
        )}
      </AnimatePresence>
    </section>
  );
}

function MemberActionDialog({
  action,
  roles,
  session,
  workspaceId,
  onClose,
  onSaved,
}: {
  action: MemberAction;
  roles: InvitationRole[];
  session: LoginSession;
  workspaceId: string;
  onClose: () => void;
  onSaved: (member: OrganizationMember) => void;
}) {
  const { history, loading, saving, error, reason, setReason, role, setRole, suspend, submit } =
    useMemberAction(action, roles, session, workspaceId, onSaved);
  const title =
    action.kind === "history"
      ? "Lịch sử thay đổi"
      : action.kind === "role"
        ? "Đổi vai trò"
        : suspend
          ? "Đình chỉ thành viên"
          : "Kích hoạt lại thành viên";
  return (
    <Dialog title={title} description={action.member.email} onClose={onClose} busy={saving}>
      {error && <Notice>{error}</Notice>}
      {action.kind === "history" ? (
        loading ? (
          <p role="status" className="mt-5">
            Đang tải lịch sử…
          </p>
        ) : (
          <div className="mt-5 grid gap-4">
            {!error && history.length === 0 && <p className="text-muted">Chưa có thay đổi nào.</p>}
            {history.map((change) => (
              <article key={change.id} className="border-line rounded-xl border p-4">
                <p className="font-semibold">
                  {change.changeType === "ROLE_CHANGED"
                    ? `${roleNames[change.previousRole] ?? change.previousRole} → ${roleNames[change.newRole] ?? change.newRole}`
                    : `${statusNames[change.previousStatus]} → ${statusNames[change.newStatus]}`}
                </p>
                <p className="text-muted mt-1 text-sm">
                  {change.actorEmail ?? "Tài khoản không còn khả dụng"} ·{" "}
                  <time dateTime={change.changedAt}>{formatDate(change.changedAt)}</time>
                </p>
                <p className="mt-2 whitespace-pre-wrap break-words text-sm">{change.reason}</p>
              </article>
            ))}
          </div>
        )
      ) : (
        <form onSubmit={submit} className="mt-5">
          {action.kind === "role" && (
            <>
              <label htmlFor="member-role" className="block text-sm font-semibold">
                Vai trò mới
              </label>
              <select
                id="member-role"
                className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent p-3"
                value={role}
                onChange={(event) => setRole(event.target.value as InvitationRole)}
                disabled={saving}
              >
                {roles
                  .filter((item) => item !== action.member.role)
                  .map((item) => (
                    <option key={item} value={item}>
                      {roleNames[item]}
                    </option>
                  ))}
              </select>
            </>
          )}
          <label htmlFor="member-reason" className="mt-4 block text-sm font-semibold">
            Lý do thay đổi (bắt buộc)
          </label>
          <textarea
            id="member-reason"
            className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent p-3"
            required
            maxLength={500}
            rows={3}
            placeholder="Nhập lý do thay đổi nhân sự"
            value={reason}
            onChange={(event) => setReason(event.target.value)}
            disabled={saving}
          />
          <div className="mt-5 flex flex-wrap justify-end gap-3">
            <button
              type="button"
              className="border-line rounded-md border px-4 py-2"
              disabled={saving}
              onClick={onClose}
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={saving || !reason.trim()}
              className={`rounded-md px-4 py-2 font-semibold disabled:opacity-50 ${action.kind === "status" && suspend ? "bg-danger-soft text-danger" : "bg-brand text-white"}`}
            >
              {saving ? "Đang lưu…" : "Xác nhận"}
            </button>
          </div>
        </form>
      )}
    </Dialog>
  );
}
function Notice({ children }: { children: string }) {
  return (
    <p role="alert" className="bg-danger-soft text-danger mt-4 rounded-xl p-4 text-sm">
      {children}
    </p>
  );
}
