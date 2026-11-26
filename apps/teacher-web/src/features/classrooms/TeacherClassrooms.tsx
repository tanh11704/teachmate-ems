import { useState, type SyntheticEvent } from "react";
import { AnimatePresence } from "framer-motion";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import { ConfirmDialog, Dialog } from "@teachmate/ui";
import type { Classroom } from "./api";
import { useTeacherClassrooms } from "./useTeacherClassrooms";
import { ClassroomShare, EnrollmentCount } from "./ClassroomShare";
import { ClassroomPanel } from "./ClassroomPanel";
import { CollaborationInvitations } from "./CollaborationInvitations";
import { CollaboratorRoleBadge } from "./CollaboratorRoleBadge";
import { QuotaNotice } from "../subscription/QuotaNotice";
import { useEntitlement } from "../subscription/useEntitlement";
import {
  academicYearOptions,
  filterByAcademicYear,
  isValidAcademicYear,
  UNASSIGNED_YEAR,
} from "./academicYear";
export function TeacherClassrooms() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  if (!session || !workspace) return null;
  return (
    <WorkspaceClassrooms
      key={`${session.user.id}:${workspace.workspaceId}`}
      session={session}
      workspace={workspace}
    />
  );
}
function WorkspaceClassrooms({
  session,
  workspace,
}: {
  session: LoginSession;
  workspace: { workspaceId: string; workspaceName: string };
}) {
  const {
    classrooms,
    loading,
    creating,
    busyClassroomId,
    error,
    create,
    update,
    archive: archiveItem,
    clone: cloneItem,
    refreshOne,
    reload,
  } = useTeacherClassrooms(session, workspace.workspaceId);
  const canManage = hasPermission(session, "CLASSROOM_MANAGE", workspace.workspaceId);
  const entitlement = useEntitlement(session, workspace.workspaceId);
  const classroomQuota = entitlement.quotaFor("CLASSROOMS");
  // The server stays authoritative; the UI only pre-empts a create it already knows will fail.
  const quotaReached = classroomQuota?.usageStatus === "REACHED";
  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<Classroom | null>(null);
  const [selectedId, setSelectedId] = useState("");
  const [archiving, setArchiving] = useState<Classroom | null>(null);
  const [yearFilter, setYearFilter] = useState("");
  const [yearError, setYearError] = useState("");
  const visibleClassrooms = filterByAcademicYear(classrooms, yearFilter);
  function valid(form: FormData) {
    const ok = isValidAcademicYear(String(form.get("academicYear") ?? ""));
    setYearError(ok ? "" : "Năm học phải có dạng YYYY-YYYY gồm hai năm liên tiếp.");
    return ok;
  }
  const selected = classrooms.find((item) => item.id === selectedId);
  async function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    if (!valid(form)) return;
    if (!event.currentTarget.reportValidity()) return;
    const created = await create(input(form));
    if (created) formElement.reset();
    // Refresh usage either way: a 409 PLAN_QUOTA_REACHED means the cached count is stale.
    entitlement.reload();
  }
  async function saveEdit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    if (!valid(form)) return;
    if (!event.currentTarget.reportValidity()) return;
    if (editing && (await update(editing.id, input(form)))) setEditing(null);
  }
  function clone(item: Classroom) {
    void cloneItem(item).then((success) => {
      if (success) entitlement.reload();
    });
  }
  return (
    <section>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-brand text-sm font-semibold">{workspace.workspaceName}</p>
          <h1 className="mt-2 text-3xl font-bold">Lớp học của bạn</h1>
          <p className="text-muted mt-3">Mở một lớp để quản lý học sinh và điều kiện tham gia.</p>
        </div>
        {canManage && (
          <button
            type="button"
            aria-expanded={createOpen}
            aria-controls="create-classroom-panel"
            aria-describedby={quotaReached ? "classroom-quota-notice" : undefined}
            disabled={quotaReached && !createOpen}
            onClick={() => setCreateOpen((open) => !open)}
            className="bg-brand cursor-pointer rounded-md px-4 py-3 font-semibold text-white no-underline shadow-sm enabled:hover:shadow-md enabled:hover:brightness-95 enabled:active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-50"
          >
            {createOpen ? "Đóng form tạo" : "Tạo lớp mới"}
          </button>
        )}
      </div>
      {canManage && <QuotaNotice id="classroom-quota-notice" quota={classroomQuota} />}
      {error && (
        <p className="bg-danger-soft text-danger mt-5 rounded-md p-3" role="alert">
          {error}
        </p>
      )}
      <CollaborationInvitations
        session={session}
        tenantId={workspace.workspaceId}
        onAccepted={reload}
      />
      <div
        className={`mt-8 grid items-start gap-6 ${canManage && createOpen ? "xl:grid-cols-[1.3fr_.7fr]" : ""}`}
      >
        <div>
          <label className="mb-4 block" htmlFor="year-filter">
            Lọc theo năm học
            <select
              id="year-filter"
              className="border-line bg-paper mt-2 block rounded-md border p-2"
              value={yearFilter}
              onChange={(event) => setYearFilter(event.target.value)}
            >
              <option value="">Tất cả năm học</option>
              {academicYearOptions(classrooms).map((year) => (
                <option key={year} value={year}>
                  {year === UNASSIGNED_YEAR ? "Chưa gán năm học" : year}
                </option>
              ))}
            </select>
          </label>
          {loading ? (
            <p role="status">Đang tải lớp học…</p>
          ) : !classrooms.length ? (
            <EmptyState />
          ) : !visibleClassrooms.length ? (
            <p>Không có lớp trong năm học này.</p>
          ) : (
            <div className="grid auto-rows-fr gap-4 sm:grid-cols-2">
              {visibleClassrooms.map((classroom) => (
                <article
                  className={`border-line bg-paper hover:border-brand/40 flex min-w-0 flex-col rounded-xl border p-5 transition-[border-color,box-shadow] duration-200 hover:shadow-[var(--surface-shadow)] ${classroom.status === "ARCHIVED" ? "bg-app/60" : ""}`}
                  key={classroom.id}
                >
                  <div className="flex min-w-0 flex-wrap items-center gap-2">
                    <p className="text-brand min-w-0 truncate text-sm">
                      {classroom.subject} {classroom.gradeLevel}
                    </p>
                    <CollaboratorRoleBadge role={classroom.myRole} />
                  </div>
                  {/* One-line title keeps the share block and action aligned across cards. */}
                  <h2 className="mt-2 truncate text-xl font-bold" title={classroom.name}>
                    {classroom.name}
                  </h2>
                  <p className="text-muted mt-2 text-sm">
                    {classroom.academicYear
                      ? `Năm học ${classroom.academicYear}`
                      : "Chưa gán năm học"}
                  </p>
                  <EnrollmentCount classroom={classroom} />
                  <ClassroomShare classroom={classroom} />
                  <button
                    type="button"
                    className="border-line text-brand hover:border-brand hover:bg-brand-soft mt-auto self-start rounded-md border px-4 py-2 font-semibold"
                    onClick={() => setSelectedId(classroom.id)}
                  >
                    Chi tiết lớp
                  </button>
                </article>
              ))}
            </div>
          )}
        </div>
        {canManage ? (
          <div
            id="create-classroom-panel"
            hidden={!createOpen}
            className="order-first min-w-0 xl:order-last"
          >
            <form
              className="border-line bg-paper rounded-xl border p-6 shadow-sm"
              id="create-classroom"
              onSubmit={submit}
              noValidate
            >
              <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">
                Khởi tạo nhanh
              </p>
              <h2 className="mt-2 text-2xl font-bold">Tạo lớp học</h2>
              <p className="text-muted mt-2 text-sm">Điền thông tin cơ bản và năm học nếu có.</p>
              <label className="mt-6 block text-sm font-semibold" htmlFor="class-name">
                Tên lớp
              </label>
              <input
                className="border-line bg-paper focus:border-brand mt-2 w-full rounded-md border px-4 py-3 outline-none transition"
                id="class-name"
                name="name"
                placeholder="Ví dụ: Toán 12A1"
                maxLength={160}
                required
              />
              <label className="mt-5 block text-sm font-semibold" htmlFor="class-subject">
                Môn học
              </label>
              <input
                className="border-line bg-paper focus:border-brand mt-2 w-full rounded-md border px-4 py-3 outline-none transition"
                id="class-subject"
                name="subject"
                placeholder="Toán học"
                maxLength={120}
                required
              />
              <label className="mt-5 block text-sm font-semibold" htmlFor="class-grade">
                Khối / trình độ <span className="text-muted font-normal">(không bắt buộc)</span>
              </label>
              <input
                className="border-line bg-paper focus:border-brand mt-2 w-full rounded-md border px-4 py-3 outline-none transition"
                id="class-grade"
                name="gradeLevel"
                placeholder="Lớp 12"
                maxLength={80}
              />
              <AcademicYearField id="create-year" />
              {yearError && (
                <p role="alert" className="text-danger mt-2">
                  {yearError}
                </p>
              )}
              <button
                aria-describedby={quotaReached ? "classroom-quota-notice" : undefined}
                className={`bg-brand mt-7 w-full cursor-pointer rounded-md px-5 py-3 font-semibold text-white shadow-sm enabled:hover:brightness-95 disabled:opacity-60 ${creating ? "disabled:cursor-wait" : "disabled:cursor-not-allowed"}`}
                disabled={creating || quotaReached}
                type="submit"
              >
                {creating ? "Đang tạo lớp…" : classrooms.length ? "Tạo lớp" : "Tạo lớp đầu tiên"}
              </button>
            </form>
          </div>
        ) : (
          <aside className="border-line bg-paper rounded-xl border p-6 shadow-sm">
            <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">Chỉ xem</p>
            <h2 className="mt-2 text-xl font-bold">Bạn không có quyền tạo lớp</h2>
            <p className="text-muted mt-2 text-sm leading-6">
              Hãy liên hệ chủ sở hữu hoặc người quản lý của workspace để được cấp quyền quản lý lớp
              học.
            </p>
          </aside>
        )}
      </div>
      <AnimatePresence>
        {selected && (
          <ClassroomPanel
            key={selected.id}
            classroom={selected}
            session={session}
            tenantId={workspace.workspaceId}
            canManage={canManage}
            busy={Boolean(busyClassroomId)}
            error={error}
            onClose={() => setSelectedId("")}
            onEdit={() => {
              setYearError("");
              setEditing(selected);
            }}
            onClone={() => clone(selected)}
            onArchive={() => setArchiving(selected)}
            onChanged={() => void refreshOne(selected.id)}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {editing && (
          <EditClassroomForm
            classroom={editing}
            error={yearError || error}
            saving={busyClassroomId === editing.id}
            onCancel={() => setEditing(null)}
            onSubmit={saveEdit}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {archiving && (
          <ConfirmDialog
            title={`Lưu trữ lớp ${archiving.name}?`}
            description="Học sinh sẽ không thể tiếp tục tham gia bằng mã. Dữ liệu lớp vẫn được giữ lại."
            confirmLabel="Lưu trữ lớp"
            warning
            busy={Boolean(busyClassroomId)}
            onCancel={() => setArchiving(null)}
            onConfirm={() =>
              void archiveItem(archiving).then((success) => {
                if (success) {
                  setArchiving(null);
                  entitlement.reload();
                }
              })
            }
          />
        )}
      </AnimatePresence>
    </section>
  );
}
function input(form: FormData) {
  return {
    name: String(form.get("name") ?? ""),
    subject: String(form.get("subject") ?? ""),
    gradeLevel: String(form.get("gradeLevel") ?? ""),
    academicYear: String(form.get("academicYear") ?? "").trim() || null,
  };
}
function EditClassroomForm({
  error,
  classroom,
  saving,
  onCancel,
  onSubmit,
}: {
  classroom: Classroom;
  error: string;
  saving: boolean;
  onCancel: () => void;
  onSubmit: (event: SyntheticEvent<HTMLFormElement, SubmitEvent>) => Promise<void>;
}) {
  return (
    <Dialog title="Chỉnh sửa lớp" onClose={onCancel} busy={saving}>
      <form noValidate onSubmit={(event) => void onSubmit(event)}>
        {error && (
          <p role="alert" className="bg-danger-soft text-danger rounded-md p-3">
            {error}
          </p>
        )}
        <FormField
          id="edit-name"
          label="Tên lớp"
          name="name"
          value={classroom.name}
          maxLength={160}
        />
        <FormField
          id="edit-subject"
          label="Môn học"
          name="subject"
          value={classroom.subject}
          maxLength={120}
        />
        <FormField
          id="edit-grade"
          label="Khối / trình độ (không bắt buộc)"
          name="gradeLevel"
          value={classroom.gradeLevel ?? ""}
          maxLength={80}
          required={false}
        />
        <AcademicYearField id="edit-year" value={classroom.academicYear ?? ""} />
        <div className="mt-7 flex justify-end gap-3">
          <button
            className="border-line hover:bg-app cursor-pointer rounded-md border bg-transparent px-4 py-2.5 font-semibold"
            onClick={onCancel}
            type="button"
          >
            Hủy
          </button>
          <button
            className="bg-brand cursor-pointer rounded-md px-4 py-2.5 font-semibold text-white enabled:hover:brightness-95 disabled:opacity-60"
            disabled={saving}
            type="submit"
          >
            {saving ? "Đang lưu…" : "Lưu thay đổi"}
          </button>
        </div>
      </form>
    </Dialog>
  );
}

function FormField({
  id,
  label,
  name,
  value,
  maxLength,
  required = true,
}: {
  id: string;
  label: string;
  name: string;
  value: string;
  maxLength: number;
  required?: boolean;
}) {
  return (
    <label className="mt-5 block text-sm font-semibold" htmlFor={id}>
      {label}
      <input
        className="border-line bg-paper focus:border-brand mt-2 w-full rounded-md border px-4 py-3 font-normal outline-none transition"
        defaultValue={value}
        id={id}
        maxLength={maxLength}
        name={name}
        required={required}
      />
    </label>
  );
}

function EmptyState() {
  return (
    <div className="border-line bg-paper flex min-h-80 flex-col justify-center rounded-xl border p-8">
      <span className="bg-brand-soft text-brand grid size-12 place-items-center rounded-full text-2xl">
        +
      </span>
      <h2 className="mt-6 text-2xl font-bold">Không gian đã sẵn sàng</h2>
      <p className="text-muted mt-2 max-w-md">
        Đây là không gian cá nhân dành riêng cho bạn. Tạo lớp đầu tiên rồi chia sẻ mã tham gia cho
        học sinh.
      </p>
      <a className="action-link text-brand mt-5 self-start" href="#create-classroom">
        Điền thông tin lớp học →
      </a>
    </div>
  );
}

function AcademicYearField({ id, value = "" }: { id: string; value?: string }) {
  return (
    <div className="mt-5">
      <label htmlFor={id} className="block text-sm font-semibold">
        Năm học (không bắt buộc)
      </label>
      <input
        id={id}
        name="academicYear"
        defaultValue={value}
        placeholder="2026-2027"
        inputMode="numeric"
        pattern="[0-9]{4}-[0-9]{4}"
        aria-describedby={`${id}-hint`}
        className="border-line bg-paper mt-2 w-full rounded-md border px-4 py-3"
      />
      <p id={`${id}-hint`} className="text-muted mt-1 text-sm">
        Hai năm liên tiếp, ví dụ 2026-2027. Để trống nếu chưa gán.
      </p>
    </div>
  );
}
