import { useEffect, useState, type ReactNode, type SyntheticEvent } from "react";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { JoinControls } from "./JoinControls";
import { Roster } from "./Roster";
import { motion } from "framer-motion";
import {
  archiveClassroom,
  cloneClassroom,
  createClassroom,
  listClassrooms,
  updateClassroom,
  type Classroom,
} from "./api";

const studentWebUrl = import.meta.env.VITE_STUDENT_WEB_URL ?? "http://localhost:5174";
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function TeacherClassrooms() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const canManage = Boolean(
    session && workspace && hasPermission(session, "CLASSROOM_MANAGE", workspace.workspaceId),
  );
  const [classrooms, setClassrooms] = useState<Classroom[]>([]);
  const [loading, setLoading] = useState(true);
  const [creating, setCreating] = useState(false);
  const [busyClassroomId, setBusyClassroomId] = useState("");
  const [editing, setEditing] = useState<Classroom | null>(null);
  const [error, setError] = useState("");

  useEffect(() => {
    setClassrooms([]);
    setError("");
    setLoading(true);
    if (!session || !workspace) {
      setLoading(false);
      return;
    }
    let active = true;
    void listClassrooms(apiBaseUrl, session, workspace.workspaceId)
      .then((items) => active && setClassrooms(items))
      .catch((reason: unknown) => active && setError(messageOf(reason)))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [session, workspace]);

  if (!session || !workspace) return null;

  async function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    setCreating(true);
    setError("");
    try {
      const created = await createClassroom(apiBaseUrl, session!, workspace!.workspaceId, {
        name: String(form.get("name") ?? ""),
        subject: String(form.get("subject") ?? ""),
        gradeLevel: String(form.get("gradeLevel") ?? ""),
      });
      setClassrooms((current) => [created, ...current]);
      formElement.reset();
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setCreating(false);
    }
  }

  async function saveEdit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    if (!editing) return;
    const form = new FormData(event.currentTarget);
    setBusyClassroomId(editing.id);
    setError("");
    try {
      const updated = await updateClassroom(
        apiBaseUrl,
        session!,
        workspace!.workspaceId,
        editing.id,
        {
          name: String(form.get("name") ?? ""),
          subject: String(form.get("subject") ?? ""),
          gradeLevel: String(form.get("gradeLevel") ?? ""),
        },
      );
      replaceClassroom(updated);
      setEditing(null);
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusyClassroomId("");
    }
  }

  async function archive(item: Classroom) {
    if (!window.confirm(`Lưu trữ lớp “${item.name}”? Học sinh sẽ không thể tiếp tục tham gia.`))
      return;
    await runLifecycle(item.id, async () => {
      const archived = await archiveClassroom(
        apiBaseUrl,
        session!,
        workspace!.workspaceId,
        item.id,
      );
      replaceClassroom(archived);
      if (editing?.id === item.id) setEditing(null);
    });
  }

  async function clone(item: Classroom) {
    await runLifecycle(item.id, async () => {
      const cloned = await cloneClassroom(apiBaseUrl, session!, workspace!.workspaceId, item.id);
      setClassrooms((current) => [cloned, ...current]);
    });
  }

  async function runLifecycle(classroomId: string, action: () => Promise<void>) {
    setBusyClassroomId(classroomId);
    setError("");
    try {
      await action();
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusyClassroomId("");
    }
  }

  function replaceClassroom(updated: Classroom) {
    setClassrooms((current) => current.map((item) => (item.id === updated.id ? updated : item)));
  }

  return (
    <motion.section initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }}>
      <p className="text-brand text-sm font-semibold uppercase tracking-[.16em]">
        {workspace.workspaceName}
      </p>
      <div className="mt-3 flex flex-wrap items-end justify-between gap-5">
        <div>
          <h1 className="font-display text-ink text-3xl font-bold tracking-[-.04em] sm:text-4xl md:text-6xl">
            Lớp học của bạn
          </h1>
          <p className="text-muted mt-4 max-w-2xl text-base sm:text-lg">
            Bắt đầu ngay trong không gian cá nhân. Bạn chưa cần tạo tổ chức hay thiết lập thanh
            toán.
          </p>
        </div>
        {!loading && classrooms.length > 0 && canManage && (
          <a
            className="bg-brand rounded-md px-5 py-3 font-semibold text-white no-underline shadow-sm transition hover:opacity-90"
            href="#create-classroom"
          >
            Tạo lớp mới
          </a>
        )}
      </div>

      {error && (
        <p className="mt-6 rounded-md border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          {error}
        </p>
      )}

      <div className="mt-10 grid gap-6 xl:grid-cols-[1.3fr_.7fr]">
        <div>
          {loading ? (
            <p className="text-muted">Đang tải lớp học…</p>
          ) : classrooms.length === 0 ? (
            <EmptyState />
          ) : (
            <div className="grid gap-4 sm:grid-cols-2">
              {classrooms.map((classroom, index) => (
                <motion.article
                  className="border-line bg-paper rounded-xl border p-5 shadow-sm sm:p-6"
                  key={classroom.id}
                  initial={{ opacity: 0, y: 12 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: index * 0.05 }}
                  whileHover={{ y: -3 }}
                >
                  <div className="flex flex-wrap items-start justify-between gap-3 sm:gap-4">
                    <div>
                      <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">
                        {classroom.subject}
                      </p>
                      <h2 className="mt-2 text-xl font-bold">{classroom.name}</h2>
                      {classroom.gradeLevel && (
                        <p className="text-muted mt-1 text-sm">{classroom.gradeLevel}</p>
                      )}
                    </div>
                    <span
                      className={`rounded-full px-3 py-1 text-xs font-bold ${classroom.status === "ACTIVE" ? "bg-brand-soft text-brand" : "bg-slate-100 text-slate-500"}`}
                    >
                      {classroom.status === "ACTIVE" ? "Đang hoạt động" : "Đã lưu trữ"}
                    </span>
                  </div>
                  <div className="border-line mt-7 border-t pt-4">
                    <span className="text-muted text-xs uppercase tracking-wide">Mã tham gia</span>
                    <p className="mt-1 font-mono text-lg font-bold tracking-[.18em]">
                      {classroom.joinCode}
                    </p>
                    {classroom.status === "ACTIVE" && (
                      <a
                        className="text-brand mt-2 inline-block text-sm"
                        href={`${studentWebUrl}/classrooms?code=${encodeURIComponent(classroom.joinCode)}`}
                        target="_blank"
                        rel="noreferrer"
                      >
                        Liên kết mời học sinh
                      </a>
                    )}
                  </div>
                  {canManage && (
                    <div
                      aria-label={`Thao tác với lớp ${classroom.name}`}
                      className="mt-5 flex items-center gap-2"
                      role="group"
                    >
                      <ClassroomAction
                        label="Chỉnh sửa lớp"
                        disabled={
                          busyClassroomId === classroom.id || classroom.status === "ARCHIVED"
                        }
                        onClick={() => setEditing(classroom)}
                      >
                        <EditIcon />
                      </ClassroomAction>
                      <ClassroomAction
                        label="Nhân bản lớp"
                        disabled={busyClassroomId === classroom.id}
                        onClick={() => void clone(classroom)}
                      >
                        <CloneIcon />
                      </ClassroomAction>
                      {classroom.status === "ACTIVE" && (
                        <ClassroomAction
                          label="Lưu trữ lớp"
                          tone="warning"
                          disabled={busyClassroomId === classroom.id}
                          onClick={() => void archive(classroom)}
                        >
                          <ArchiveIcon />
                        </ClassroomAction>
                      )}
                    </div>
                  )}
                  {canManage && classroom.status === "ACTIVE" && (
                    <JoinControls
                      session={session}
                      tenantId={workspace.workspaceId}
                      classroomId={classroom.id}
                      onCodeChange={(code) => replaceClassroom({ ...classroom, joinCode: code })}
                    />
                  )}
                  <Roster
                    session={session}
                    tenantId={workspace.workspaceId}
                    classroomId={classroom.id}
                  />
                </motion.article>
              ))}
            </div>
          )}
        </div>

        {canManage ? (
          <form
            className="border-line bg-paper rounded-xl border p-6 shadow-sm"
            id="create-classroom"
            onSubmit={submit}
          >
            <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">
              Khởi tạo nhanh
            </p>
            <h2 className="mt-2 text-2xl font-bold">Tạo lớp học</h2>
            <p className="text-muted mt-2 text-sm">Chỉ cần ba thông tin cơ bản để bắt đầu.</p>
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
            <button
              className="bg-brand mt-7 w-full cursor-pointer rounded-md px-5 py-3 font-semibold text-white shadow-sm transition hover:opacity-90 disabled:cursor-wait disabled:opacity-60"
              disabled={creating}
              type="submit"
            >
              {creating ? "Đang tạo lớp…" : "Tạo lớp đầu tiên"}
            </button>
          </form>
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
      {editing && (
        <EditClassroomForm
          classroom={editing}
          saving={busyClassroomId === editing.id}
          onCancel={() => setEditing(null)}
          onSubmit={saveEdit}
        />
      )}
    </motion.section>
  );
}

function EditClassroomForm({
  classroom,
  saving,
  onCancel,
  onSubmit,
}: {
  classroom: Classroom;
  saving: boolean;
  onCancel: () => void;
  onSubmit: (event: SyntheticEvent<HTMLFormElement, SubmitEvent>) => Promise<void>;
}) {
  return (
    <motion.div
      className="fixed inset-0 z-50 grid place-items-center bg-slate-950/40 p-4 backdrop-blur-sm"
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      role="dialog"
      aria-modal="true"
      aria-labelledby="edit-classroom-title"
    >
      <motion.form
        className="border-line bg-paper w-full max-w-lg rounded-2xl border p-7 shadow-2xl"
        initial={{ opacity: 0, scale: 0.96, y: 12 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        onSubmit={(event) => void onSubmit(event)}
      >
        <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">Thông tin lớp học</p>
        <h2 className="mt-2 text-2xl font-bold" id="edit-classroom-title">
          Chỉnh sửa lớp
        </h2>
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
        <div className="mt-7 flex justify-end gap-3">
          <button
            className="border-line cursor-pointer rounded-md border bg-transparent px-4 py-2.5 font-semibold"
            onClick={onCancel}
            type="button"
          >
            Hủy
          </button>
          <button
            className="bg-brand cursor-pointer rounded-md px-4 py-2.5 font-semibold text-white disabled:opacity-60"
            disabled={saving}
            type="submit"
          >
            {saving ? "Đang lưu…" : "Lưu thay đổi"}
          </button>
        </div>
      </motion.form>
    </motion.div>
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

function ClassroomAction({
  label,
  tone = "default",
  disabled,
  onClick,
  children,
}: {
  label: string;
  tone?: "default" | "warning";
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  const toneClasses =
    tone === "warning"
      ? "border-amber-200 text-amber-700 hover:border-amber-300 hover:bg-amber-50"
      : "border-line text-muted hover:border-brand hover:bg-brand-soft hover:text-brand";
  return (
    <span className="group/action relative inline-flex">
      <button
        aria-label={label}
        className={`grid size-10 cursor-pointer place-items-center rounded-full border bg-transparent transition disabled:cursor-not-allowed disabled:opacity-40 ${toneClasses}`}
        disabled={disabled}
        onClick={onClick}
        type="button"
      >
        {children}
      </button>
      <span
        className="bg-ink pointer-events-none invisible absolute bottom-full left-1/2 z-30 mb-2 -translate-x-1/2 translate-y-1 whitespace-nowrap rounded-md px-2.5 py-1.5 text-xs font-medium text-white opacity-0 shadow-lg transition group-focus-within/action:visible group-focus-within/action:translate-y-0 group-focus-within/action:opacity-100 group-hover/action:visible group-hover/action:translate-y-0 group-hover/action:opacity-100"
        role="tooltip"
      >
        {label}
      </span>
    </span>
  );
}

function EditIcon() {
  return (
    <svg aria-hidden="true" className="size-5" fill="none" viewBox="0 0 24 24">
      <path
        d="M4 20h4l11-11a2.8 2.8 0 0 0-4-4L4 16v4Zm9.5-13.5 4 4"
        stroke="currentColor"
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeWidth="1.8"
      />
    </svg>
  );
}

function CloneIcon() {
  return (
    <svg aria-hidden="true" className="size-5" fill="none" viewBox="0 0 24 24">
      <rect height="13" rx="2" stroke="currentColor" strokeWidth="1.8" width="13" x="8" y="8" />
      <path
        d="M16 8V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h3"
        stroke="currentColor"
        strokeLinecap="round"
        strokeWidth="1.8"
      />
    </svg>
  );
}

function ArchiveIcon() {
  return (
    <svg aria-hidden="true" className="size-5" fill="none" viewBox="0 0 24 24">
      <path
        d="M4 7h16v13H4V7Zm-1-4h18v4H3V3Zm6 9h6"
        stroke="currentColor"
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeWidth="1.8"
      />
    </svg>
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
      <a className="text-brand mt-5 font-semibold no-underline" href="#create-classroom">
        Điền thông tin lớp học →
      </a>
    </div>
  );
}

function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Đã có lỗi xảy ra. Vui lòng thử lại.";
}
