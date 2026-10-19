import { useState, type SyntheticEvent } from "react";
import { AnimatePresence } from "framer-motion";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import type { ApiFieldError } from "@teachmate/api-client";
import { ConfirmDialog, Dialog } from "@teachmate/ui";
import type { SaveSubjectInput, Subject, SubjectFilter, SubjectStatus } from "./api";
import { SubjectTree } from "./SubjectTree";
import { useSubjects } from "./useSubjects";

export function CurriculumPage() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  if (!session || !workspace) return null;
  return (
    <WorkspaceCurriculum
      key={`${session.user.id}:${workspace.workspaceId}`}
      session={session}
      workspace={workspace}
    />
  );
}

function WorkspaceCurriculum({
  session,
  workspace,
}: {
  session: LoginSession;
  workspace: { workspaceId: string; workspaceName: string };
}) {
  const [filter, setFilter] = useState<SubjectFilter>({ status: "ACTIVE" });
  const { subjects, loading, busy, error, fieldErrors, create, update, archive, clearErrors } =
    useSubjects(session, workspace.workspaceId, filter);
  const canAuthor = hasPermission(session, "CONTENT_AUTHOR", workspace.workspaceId);
  const [editing, setEditing] = useState<Subject | null>(null);
  const [archiving, setArchiving] = useState<Subject | null>(null);
  const [selectedId, setSelectedId] = useState("");
  const selected = subjects.find((subject) => subject.id === selectedId);

  function search(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setFilter({
      q: String(form.get("q") ?? "").trim(),
      gradeLevel: String(form.get("gradeLevel") ?? "").trim(),
      status: (String(form.get("status") ?? "") || undefined) as SubjectStatus | undefined,
    });
  }
  async function submitCreate(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const formElement = event.currentTarget;
    if (await create(subjectInput(new FormData(formElement)))) formElement.reset();
  }
  async function submitEdit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    if (editing && (await update(editing.id, subjectInput(new FormData(event.currentTarget)))))
      setEditing(null);
  }
  function openEdit(subject: Subject) {
    clearErrors();
    setEditing(subject);
  }

  return (
    <section>
      <p className="text-brand text-sm font-semibold">{workspace.workspaceName}</p>
      <h1 className="mt-2 text-3xl font-bold">Chương trình học</h1>
      <p className="text-muted mt-3">Quản lý Môn → Chương → Bài học → Concept.</p>
      {error && !editing && (
        <p className="bg-danger-soft text-danger mt-5 rounded-md p-3" role="alert">
          {error}
        </p>
      )}
      <div className="mt-8 grid items-start gap-6 xl:grid-cols-[1.3fr_.7fr]">
        <div className="min-w-0">
          <form
            aria-label="Tìm môn học"
            className="border-line bg-paper grid gap-3 rounded-xl border p-4 sm:grid-cols-[1fr_10rem_10rem_auto]"
            onSubmit={search}
          >
            <input
              aria-label="Tên môn"
              className={inputClass}
              name="q"
              placeholder="Tìm theo tên môn"
            />
            <input
              aria-label="Khối"
              className={inputClass}
              name="gradeLevel"
              placeholder="Lớp 10"
            />
            <select
              aria-label="Trạng thái"
              className={inputClass}
              defaultValue="ACTIVE"
              name="status"
              onChange={(event) => event.currentTarget.form?.requestSubmit()}
            >
              <option value="ACTIVE">Đang dùng</option>
              <option value="ARCHIVED">Đã lưu trữ</option>
              <option value="">Tất cả</option>
            </select>
            <button className={secondaryButton} type="submit">
              Tìm
            </button>
          </form>
          {loading ? (
            <p className="mt-6" role="status">
              Đang tải môn học…
            </p>
          ) : !subjects.length ? (
            <p className="border-line bg-paper text-muted mt-6 rounded-xl border p-8">
              Chưa có môn học nào khớp bộ lọc.
            </p>
          ) : (
            <ul className="mt-6 grid gap-3">
              {subjects.map((subject) => (
                <li
                  className={`border-line bg-paper flex flex-wrap items-center gap-3 rounded-xl border p-4 ${subject.status === "ARCHIVED" ? "bg-app/60" : ""}`}
                  key={subject.id}
                >
                  <div className="min-w-0 flex-1">
                    <h2 className="truncate text-lg font-bold">{subject.name}</h2>
                    <p className="text-muted truncate text-sm">
                      {subject.gradeLevel}
                      {subject.framework && ` · ${subject.framework}`}
                      {subject.status === "ARCHIVED" && " · Đã lưu trữ"}
                    </p>
                  </div>
                  <button
                    className={secondaryButton}
                    onClick={() => setSelectedId(subject.id)}
                    type="button"
                  >
                    Mở chương trình
                  </button>
                  {canAuthor && subject.status === "ACTIVE" && (
                    <>
                      <button
                        className={secondaryButton}
                        onClick={() => openEdit(subject)}
                        type="button"
                      >
                        Sửa
                      </button>
                      <button
                        className={secondaryButton}
                        onClick={() => setArchiving(subject)}
                        type="button"
                      >
                        Lưu trữ
                      </button>
                    </>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>
        {canAuthor ? (
          <form
            aria-label="Tạo môn học"
            className="border-line bg-paper rounded-xl border p-6 shadow-sm"
            onSubmit={(event) => void submitCreate(event)}
          >
            <h2 className="text-2xl font-bold">Tạo môn học</h2>
            <SubjectFields fieldErrors={editing ? [] : fieldErrors} idPrefix="create" />
            <button className={`${primaryButton} mt-7 w-full`} disabled={busy} type="submit">
              {busy ? "Đang lưu…" : "Tạo môn"}
            </button>
          </form>
        ) : (
          <aside className="border-line bg-paper rounded-xl border p-6 shadow-sm">
            <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">Chỉ xem</p>
            <h2 className="mt-2 text-xl font-bold">Bạn không có quyền soạn chương trình</h2>
          </aside>
        )}
      </div>
      <AnimatePresence>
        {selected && (
          <SubjectTree
            key={selected.id}
            canAuthor={canAuthor}
            session={session}
            subject={selected}
            tenantId={workspace.workspaceId}
            onClose={() => setSelectedId("")}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {editing && (
          <Dialog title="Sửa môn học" onClose={() => setEditing(null)} busy={busy}>
            <form onSubmit={(event) => void submitEdit(event)}>
              {error && (
                <p className="bg-danger-soft text-danger rounded-md p-3" role="alert">
                  {error}
                </p>
              )}
              <SubjectFields fieldErrors={fieldErrors} idPrefix="edit" subject={editing} />
              <div className="mt-7 flex justify-end gap-3">
                <button className={secondaryButton} onClick={() => setEditing(null)} type="button">
                  Hủy
                </button>
                <button className={primaryButton} disabled={busy} type="submit">
                  {busy ? "Đang lưu…" : "Lưu thay đổi"}
                </button>
              </div>
            </form>
          </Dialog>
        )}
      </AnimatePresence>
      <AnimatePresence>
        {archiving && (
          <ConfirmDialog
            title={`Lưu trữ môn ${archiving.name}?`}
            description="Môn đã lưu trữ chỉ còn xem được, không thể sửa cây chương trình."
            confirmLabel="Lưu trữ môn"
            warning
            busy={busy}
            onCancel={() => setArchiving(null)}
            onConfirm={() =>
              void archive(archiving.id).then((success) => {
                if (success) setArchiving(null);
              })
            }
          />
        )}
      </AnimatePresence>
    </section>
  );
}

function SubjectFields({
  idPrefix,
  subject,
  fieldErrors,
}: {
  idPrefix: string;
  subject?: Subject;
  fieldErrors: ApiFieldError[];
}) {
  const fields = [
    { name: "name", label: "Tên môn", placeholder: "Toán", maxLength: 160, required: true },
    { name: "gradeLevel", label: "Khối", placeholder: "Lớp 10", maxLength: 80, required: true },
    {
      name: "framework",
      label: "Bộ chương trình (không bắt buộc)",
      placeholder: "GDPT 2018",
      maxLength: 120,
      required: false,
    },
  ] as const;
  return fields.map((field) => {
    const id = `${idPrefix}-subject-${field.name}`;
    const fieldError = fieldErrors.find((item) => item.field === `/${field.name}`);
    return (
      <label className="mt-5 block text-sm font-semibold" htmlFor={id} key={field.name}>
        {field.label}
        <input
          aria-describedby={fieldError ? `${id}-error` : undefined}
          aria-invalid={Boolean(fieldError)}
          className={`${inputClass} mt-2 w-full font-normal`}
          defaultValue={subject?.[field.name] ?? ""}
          id={id}
          maxLength={field.maxLength}
          name={field.name}
          placeholder={field.placeholder}
          required={field.required}
        />
        {fieldError && (
          <span className="text-danger mt-1 block font-normal" id={`${id}-error`}>
            {fieldError.message}
          </span>
        )}
      </label>
    );
  });
}

function subjectInput(form: FormData): SaveSubjectInput {
  return {
    name: String(form.get("name") ?? ""),
    gradeLevel: String(form.get("gradeLevel") ?? ""),
    framework: String(form.get("framework") ?? ""),
  };
}

const inputClass =
  "border-line bg-paper focus:border-brand rounded-md border px-4 py-3 outline-none transition";
const primaryButton =
  "bg-brand cursor-pointer rounded-md px-4 py-2.5 font-semibold text-white enabled:hover:brightness-95 disabled:cursor-wait disabled:opacity-60";
const secondaryButton =
  "border-line hover:border-brand hover:bg-brand-soft text-brand cursor-pointer rounded-md border px-4 py-2 font-semibold";
