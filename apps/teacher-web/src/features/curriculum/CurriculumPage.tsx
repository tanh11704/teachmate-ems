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
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [filter, setFilter] = useState<SubjectFilter>({ status: "ACTIVE" });
  const { subjects, loading, busy, error, fieldErrors, create, update, archive, clearErrors } =
    useSubjects(session, workspace.workspaceId, filter);
  const canAuthor = hasPermission(session, "CONTENT_AUTHOR", workspace.workspaceId);
  const [editing, setEditing] = useState<Subject | null>(null);
  const [archiving, setArchiving] = useState<Subject | null>(null);
  const [selectedId, setSelectedId] = useState("");
  const [notice, setNotice] = useState("");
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
    const input = subjectInput(new FormData(formElement));
    setNotice("");
    if (await create(input)) {
      formElement.reset();
      setNotice(
        `Đã tạo môn “${input.name.trim()}”. Bấm “Soạn chương trình” ở môn đó để thêm chương và bài học.`,
      );
    }
  }
  async function submitEdit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    if (!editing) return;
    const input = subjectInput(new FormData(event.currentTarget));
    if (await update(editing.id, input)) {
      setEditing(null);
      setNotice(`Đã lưu thay đổi cho môn “${input.name.trim()}”.`);
    }
  }
  function openEdit(subject: Subject) {
    clearErrors();
    setNotice("");
    setEditing(subject);
  }

  return (
    <section>
      <p className="text-brand text-sm font-semibold">{workspace.workspaceName}</p>
      <h1 className="mt-2 text-3xl font-bold">Chương trình học</h1>
      <p className="text-muted mt-3">
        Mỗi môn học gồm các chương, mỗi chương gồm các bài học, mỗi bài học gồm các khái niệm.
      </p>
      {error && !editing && (
        <p className="bg-danger-soft text-danger mt-5 rounded-md p-3" role="alert">
          {error}
        </p>
      )}
      {notice && !error && (
        <p className="border-success/30 text-success mt-5 rounded-md border p-3" role="status">
          ✓ {notice}
        </p>
      )}
      <div className="mt-8 grid items-start gap-6 xl:grid-cols-[1.3fr_.7fr]">
        <div className="curriculum-results min-w-0">
          <div className="mb-3 flex items-center justify-between gap-3">
            <h2 className="font-semibold">Danh sách môn học</h2>
            <button
              type="button"
              aria-label="Bộ lọc môn học"
              aria-expanded={filtersOpen}
              aria-controls="curriculum-filter-panel"
              title="Bộ lọc môn học"
              onClick={() => setFiltersOpen((open) => !open)}
              className={`border-line hover:bg-brand-soft hover:text-brand grid size-10 shrink-0 place-items-center rounded-xl border ${filtersOpen ? "bg-brand-soft text-brand" : "bg-paper text-muted"}`}
            >
              <svg
                aria-hidden="true"
                className="size-5"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.8"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <path d="M4 5h16l-6 7v6l-4 2v-8L4 5Z" />
              </svg>
            </button>
          </div>
          <div id="curriculum-filter-panel" hidden={!filtersOpen}>
            <form
              aria-label="Tìm môn học"
              className="curriculum-filters border-line bg-paper items-end gap-4 rounded-xl border p-4"
              onSubmit={search}
              onReset={() => setFilter({ status: "ACTIVE" })}
            >
              <label className={filterLabel}>
                Tìm theo tên môn
                <input className={inputClass} name="q" placeholder="Ví dụ: Toán" />
              </label>
              <label className={filterLabel}>
                Khối
                <input className={inputClass} name="gradeLevel" placeholder="Ví dụ: Lớp 10" />
              </label>
              <label className={filterLabel}>
                Hiển thị
                <select
                  className={inputClass}
                  defaultValue="ACTIVE"
                  name="status"
                  onChange={(event) => event.currentTarget.form?.requestSubmit()}
                >
                  <option value="ACTIVE">Môn đang dùng</option>
                  <option value="ARCHIVED">Môn đã lưu trữ</option>
                  <option value="">Tất cả môn</option>
                </select>
              </label>
              <div className="flex flex-wrap gap-2">
                <button className={`${primaryButton} min-h-12 flex-1`} type="submit">
                  Tìm
                </button>
                <button
                  className="text-muted hover:bg-app hover:text-ink min-h-12 flex-1 whitespace-nowrap rounded-md px-4 py-2 font-medium"
                  type="reset"
                >
                  Xóa bộ lọc
                </button>
              </div>
            </form>
          </div>
          {loading ? (
            <p className="mt-6" role="status">
              Đang tải môn học…
            </p>
          ) : !subjects.length ? (
            <p className="border-line bg-paper text-muted mt-6 rounded-xl border border-dashed p-8">
              {filter.q || filter.gradeLevel
                ? "Không tìm thấy môn học phù hợp. Hãy thử xóa bớt từ khóa rồi bấm “Tìm”."
                : canAuthor && filter.status === "ACTIVE"
                  ? "Chưa có môn học nào. Hãy tạo môn học đầu tiên ở khung “Tạo môn học”."
                  : "Chưa có môn học nào ở mục này."}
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
                    className={primaryButton}
                    onClick={() => setSelectedId(subject.id)}
                    type="button"
                  >
                    {canAuthor && subject.status === "ACTIVE"
                      ? "Soạn chương trình"
                      : "Xem chương trình"}
                  </button>
                  {canAuthor && subject.status === "ACTIVE" && (
                    <>
                      <button
                        className={secondaryButton}
                        onClick={() => openEdit(subject)}
                        type="button"
                      >
                        Sửa thông tin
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
            <p className="text-muted mt-2 text-sm leading-6">
              Điền tên môn và khối lớp. Sau khi tạo, bạn sẽ thêm chương và bài học cho môn này.
            </p>
            <SubjectFields fieldErrors={editing ? [] : fieldErrors} idPrefix="create" />
            <button className={`${primaryButton} mt-7 w-full`} disabled={busy} type="submit">
              {busy ? "Đang lưu…" : "Tạo môn học"}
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
          <Dialog
            title={`Sửa thông tin môn “${editing.name}”`}
            onClose={() => setEditing(null)}
            busy={busy}
          >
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
            title={`Lưu trữ môn “${archiving.name}”?`}
            description="Môn sẽ chuyển sang mục “Môn đã lưu trữ”. Bạn vẫn xem được nội dung nhưng không thể thêm hoặc sửa nữa."
            confirmLabel="Lưu trữ môn"
            warning
            busy={busy}
            onCancel={() => setArchiving(null)}
            onConfirm={() =>
              void archive(archiving.id).then((success) => {
                if (!success) return;
                setNotice(`Đã lưu trữ môn “${archiving.name}”.`);
                setArchiving(null);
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
    {
      name: "name",
      label: "Tên môn học",
      placeholder: "Ví dụ: Toán",
      maxLength: 160,
      required: true,
    },
    {
      name: "gradeLevel",
      label: "Khối lớp",
      placeholder: "Ví dụ: Lớp 10",
      maxLength: 80,
      required: true,
    },
    {
      name: "framework",
      label: "Bộ chương trình (có thể để trống)",
      placeholder: "Ví dụ: GDPT 2018",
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
const filterLabel = "grid gap-1 text-sm font-semibold";
const secondaryButton =
  "border-line hover:border-brand hover:bg-brand-soft text-brand cursor-pointer rounded-md border px-4 py-2 font-semibold";
