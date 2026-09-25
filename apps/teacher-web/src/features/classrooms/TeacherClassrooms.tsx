import { useEffect, useState, type SyntheticEvent } from "react";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import { createClassroom, listClassrooms, type Classroom } from "./api";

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

  return (
    <motion.section initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }}>
      <p className="text-brand text-sm font-semibold uppercase tracking-[.16em]">
        {workspace.workspaceName}
      </p>
      <div className="mt-3 flex flex-wrap items-end justify-between gap-5">
        <div>
          <h1 className="font-display text-ink text-4xl font-bold tracking-[-.04em] md:text-6xl">
            Lớp học của bạn
          </h1>
          <p className="text-muted mt-4 max-w-2xl text-lg">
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
                  className="border-line bg-paper rounded-xl border p-6 shadow-sm"
                  key={classroom.id}
                  initial={{ opacity: 0, y: 12 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: index * 0.05 }}
                  whileHover={{ y: -3 }}
                >
                  <div className="flex items-start justify-between gap-4">
                    <div>
                      <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">
                        {classroom.subject}
                      </p>
                      <h2 className="mt-2 text-xl font-bold">{classroom.name}</h2>
                      {classroom.gradeLevel && (
                        <p className="text-muted mt-1 text-sm">{classroom.gradeLevel}</p>
                      )}
                    </div>
                    <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-xs font-bold">
                      Đang hoạt động
                    </span>
                  </div>
                  <div className="border-line mt-7 border-t pt-4">
                    <span className="text-muted text-xs uppercase tracking-wide">Mã tham gia</span>
                    <p className="mt-1 font-mono text-lg font-bold tracking-[.18em]">
                      {classroom.joinCode}
                    </p>
                  </div>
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
    </motion.section>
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
