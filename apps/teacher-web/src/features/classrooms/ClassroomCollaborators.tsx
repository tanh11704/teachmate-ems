import { useState, type SyntheticEvent } from "react";
import { AnimatePresence } from "framer-motion";
import type { LoginSession } from "@teachmate/auth";
import { ConfirmDialog } from "@teachmate/ui";
import type { Classroom, ClassroomCollaborator, CollaboratorRole } from "./api";
import { useClassroomCollaborators } from "./useClassroomCollaborators";
import { CollaboratorRoleBadge } from "./CollaboratorRoleBadge";
import { formatDateTime } from "./collaboratorLabels";
import { ShieldIcon, UsersIcon } from "./icons";

export function ClassroomCollaborators({
  session,
  tenantId,
  classroom,
  canAdminister,
}: {
  session: LoginSession;
  tenantId: string;
  classroom: Classroom;
  canAdminister: boolean;
}) {
  const {
    data,
    loading,
    error,
    inviting,
    inviteError,
    clearInviteError,
    busyId,
    actionError,
    invite,
    revoke,
    reload,
  } = useClassroomCollaborators(session, tenantId, classroom.id);
  const [revoking, setRevoking] = useState<ClassroomCollaborator | null>(null);
  const [success, setSuccess] = useState("");
  const [localError, setLocalError] = useState("");
  const canInvite = canAdminister && classroom.status === "ACTIVE";

  async function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = event.currentTarget;
    const values = new FormData(form);
    const email = String(values.get("email") ?? "")
      .trim()
      .toLowerCase();
    const role = String(values.get("role") ?? "CO_TEACHER") as CollaboratorRole;
    setSuccess("");
    clearInviteError();
    if (!email || !form.querySelector<HTMLInputElement>("#collaborator-email")!.checkValidity()) {
      setLocalError("Vui lòng nhập email hợp lệ của giáo viên trong tổ chức.");
      return;
    }
    setLocalError("");
    const created = await invite(email, role);
    if (created) {
      form.reset();
      setSuccess(`Đã gửi lời mời tới ${created.maskedEmail ?? "giáo viên"}.`);
    }
  }

  const emailError = localError || (inviteError?.field === "email" ? inviteError.message : "");
  const roleError = inviteError?.field === "role" ? inviteError.message : "";
  const formError = inviteError && !inviteError.field ? inviteError.message : "";

  return (
    <section aria-labelledby="collaborators-heading">
      <div className="flex items-start gap-3">
        <span className="bg-brand-soft text-brand grid size-9 shrink-0 place-items-center rounded-full">
          <UsersIcon />
        </span>
        <div className="min-w-0">
          <h3 id="collaborators-heading" className="text-lg font-bold">
            Giáo viên cộng tác
          </h3>
          <p className="text-muted text-sm">
            Mời giáo viên trong tổ chức cùng quản lý lớp này. Quyền chỉ áp dụng cho riêng lớp này.
          </p>
        </div>
      </div>

      {loading ? (
        <p role="status" className="text-muted mt-4">
          Đang tải giáo viên cộng tác…
        </p>
      ) : error ? (
        <div
          role="alert"
          className="bg-danger-soft text-danger mt-4 flex flex-wrap items-center justify-between gap-3 rounded-md p-3"
        >
          <span className="min-w-0 break-words">{error}</span>
          <button
            type="button"
            onClick={reload}
            className="border-danger/40 enabled:hover:bg-paper focus-visible:outline-danger cursor-pointer rounded-md border px-3 py-1.5 text-sm font-semibold focus-visible:outline-2"
          >
            Thử lại
          </button>
        </div>
      ) : (
        data && (
          <>
            <div className="border-line bg-paper mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border p-4">
              <div className="min-w-0 break-words">
                <p className="font-semibold">{data.owner?.displayName || "Chưa cập nhật tên"}</p>
                {data.owner?.maskedEmail && (
                  <p className="text-muted text-sm">{data.owner.maskedEmail}</p>
                )}
              </div>
              <CollaboratorRoleBadge role="OWNER" />
            </div>

            {actionError && (
              <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3">
                {actionError}
              </p>
            )}

            {data.items.length === 0 ? (
              <div className="border-line text-muted mt-3 flex items-center gap-3 rounded-xl border border-dashed p-4">
                <span className="bg-app grid size-9 shrink-0 place-items-center rounded-full">
                  <UsersIcon className="size-5" />
                </span>
                <p>Lớp chưa có giáo viên cộng tác.</p>
              </div>
            ) : (
              <ul className="mt-3 space-y-2" aria-label="Danh sách giáo viên cộng tác">
                {data.items.map((row) => {
                  const name = row.displayName || "Chưa cập nhật tên";
                  return (
                    <li
                      key={row.id}
                      className="border-line bg-paper grid items-center gap-3 rounded-xl border p-4 sm:grid-cols-[minmax(0,1fr)_auto_auto]"
                    >
                      <div className="min-w-0 break-words">
                        <p className="font-semibold">{name}</p>
                        {row.maskedEmail && <p className="text-muted text-sm">{row.maskedEmail}</p>}
                        {row.status === "PENDING" && (
                          <p className="text-muted mt-1 text-xs">
                            Hết hạn {formatDateTime(row.expiresAt)}
                          </p>
                        )}
                      </div>
                      <div className="flex flex-wrap gap-2">
                        <CollaboratorRoleBadge role={row.role} />
                        {row.status === "PENDING" && <CollaboratorRoleBadge role="PENDING" />}
                      </div>
                      {canAdminister ? (
                        <button
                          type="button"
                          aria-label={`Thu hồi quyền của ${name}`}
                          disabled={Boolean(busyId)}
                          onClick={() => setRevoking(row)}
                          className="border-line text-danger enabled:hover:border-danger/40 enabled:hover:bg-danger-soft focus-visible:outline-danger w-full cursor-pointer rounded-md border px-3 py-2 text-sm font-semibold focus-visible:outline-2 disabled:cursor-not-allowed disabled:opacity-50 sm:w-auto"
                        >
                          {busyId === row.id ? "Đang thu hồi…" : "Thu hồi"}
                        </button>
                      ) : (
                        <span className="hidden sm:block" />
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
          </>
        )
      )}

      {canInvite ? (
        <form
          noValidate
          onSubmit={(event) => void submit(event)}
          className="border-line bg-app/50 mt-5 rounded-xl border p-4"
          aria-labelledby="collaborator-invite-heading"
        >
          <h4 id="collaborator-invite-heading" className="font-semibold">
            Mời giáo viên
          </h4>
          <div className="mt-3 grid gap-3 sm:grid-cols-[minmax(0,1fr)_14rem_auto] sm:items-end">
            <div className="min-w-0">
              <label htmlFor="collaborator-email" className="block text-sm font-semibold">
                Email giáo viên
              </label>
              <input
                id="collaborator-email"
                name="email"
                type="email"
                required
                maxLength={254}
                autoComplete="off"
                placeholder="giaovien@truong.edu.vn"
                aria-invalid={Boolean(emailError)}
                aria-describedby={emailError ? "collaborator-email-error" : undefined}
                onInput={() => setLocalError("")}
                className="border-line bg-paper focus:border-brand aria-invalid:border-danger mt-2 h-11 w-full rounded-md border px-4 outline-none transition"
              />
            </div>
            <div className="min-w-0">
              <label htmlFor="collaborator-role" className="block text-sm font-semibold">
                Vai trò
              </label>
              <select
                id="collaborator-role"
                name="role"
                defaultValue="CO_TEACHER"
                aria-invalid={Boolean(roleError)}
                aria-describedby={roleError ? "collaborator-role-error" : undefined}
                className="border-line bg-paper focus:border-brand mt-2 h-11 w-full cursor-pointer rounded-md border px-3 outline-none transition"
              >
                <option value="CO_TEACHER">Đồng giáo viên</option>
                <option value="ASSISTANT">Trợ giảng</option>
              </select>
            </div>
            <button
              type="submit"
              disabled={inviting}
              className={`bg-brand focus-visible:outline-brand h-11 w-full cursor-pointer rounded-md px-5 font-semibold text-white shadow-sm transition focus-visible:outline-2 focus-visible:outline-offset-2 enabled:hover:shadow-md enabled:hover:brightness-95 enabled:active:scale-[0.98] disabled:opacity-60 sm:w-auto ${inviting ? "disabled:cursor-wait" : ""}`}
            >
              {inviting ? "Đang gửi…" : "Gửi lời mời"}
            </button>
          </div>
          {emailError && (
            <p id="collaborator-email-error" role="alert" className="text-danger mt-2 text-sm">
              {emailError}
            </p>
          )}
          {roleError && (
            <p id="collaborator-role-error" role="alert" className="text-danger mt-2 text-sm">
              {roleError}
            </p>
          )}
          {formError && (
            <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3 text-sm">
              {formError}
            </p>
          )}
          <p role="status" className="text-success mt-2 text-sm empty:hidden">
            {success}
          </p>
          <ul className="text-muted mt-4 grid gap-2 text-sm sm:grid-cols-2">
            <li className="flex min-w-0 items-start gap-2">
              <ShieldIcon className="text-info size-4 shrink-0 translate-y-0.5" />
              <span>
                <strong className="text-ink">Đồng giáo viên:</strong> quản lý học sinh, điều kiện
                tham gia và nhập danh sách.
              </span>
            </li>
            <li className="flex min-w-0 items-start gap-2">
              <ShieldIcon className="text-growth size-4 shrink-0 translate-y-0.5" />
              <span>
                <strong className="text-ink">Trợ giảng:</strong> chỉ xem lớp và danh sách học sinh.
              </span>
            </li>
          </ul>
        </form>
      ) : (
        <p className="text-muted mt-5 text-sm">
          {classroom.status === "ARCHIVED"
            ? "Lớp đã lưu trữ không thể mời thêm giáo viên."
            : "Chỉ chủ lớp hoặc quản trị tổ chức được mời và thu hồi quyền."}
        </p>
      )}

      <AnimatePresence>
        {revoking && (
          <ConfirmDialog
            title={`Thu hồi quyền của ${revoking.displayName || "giáo viên này"}?`}
            description="Quyền truy cập lớp bị gỡ ngay lập tức. Muốn cộng tác lại, bạn cần gửi lời mời mới."
            confirmLabel="Thu hồi quyền"
            warning
            busy={Boolean(busyId)}
            onCancel={() => setRevoking(null)}
            onConfirm={() =>
              void revoke(revoking).then((ok) => {
                if (ok) setRevoking(null);
              })
            }
          />
        )}
      </AnimatePresence>
    </section>
  );
}
