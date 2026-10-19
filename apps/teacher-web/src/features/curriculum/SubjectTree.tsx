import { useState, type ReactNode, type SyntheticEvent } from "react";
import { AnimatePresence } from "framer-motion";
import type { LoginSession } from "@teachmate/auth";
import type { ApiFieldError } from "@teachmate/api-client";
import { ConfirmDialog, Dialog } from "@teachmate/ui";
import type { Subject } from "./api";
import { CurriculumNodeDialog } from "./CurriculumNodeDialog";
import { LEVEL_LABELS, type CurriculumNode } from "./nodeLabels";
import { useSubjectTree } from "./useSubjectTree";

type Adding = { level: CurriculumNode["level"]; parentId: string | null };

export function SubjectTree({
  session,
  tenantId,
  subject,
  canAuthor,
  onClose,
}: {
  session: LoginSession;
  tenantId: string;
  subject: Subject;
  canAuthor: boolean;
  onClose: () => void;
}) {
  const state = useSubjectTree(session, tenantId, subject.id);
  const { tree, loading, busy, error, fieldErrors } = state;
  const [adding, setAdding] = useState<Adding | null>(null);
  const [editing, setEditing] = useState<CurriculumNode | null>(null);
  const [deleting, setDeleting] = useState<CurriculumNode | null>(null);
  const current = tree?.subject ?? subject;
  const editable = canAuthor && current.status === "ACTIVE";

  function startAdding(next: Adding) {
    state.clearErrors();
    setAdding(next);
  }
  function startEditing(node: CurriculumNode) {
    state.clearErrors();
    setEditing(node);
  }
  async function submitAdd(name: string) {
    if (!adding) return;
    const saved =
      adding.level === "CONCEPT"
        ? await state.addConcept(adding.parentId ?? "", name)
        : await state.addTopic(adding.parentId, name);
    if (saved) setAdding(null);
  }
  async function save(input: { name: string; description: string }) {
    if (!editing) return;
    const saved =
      editing.level === "CONCEPT"
        ? await state.updateConcept(editing.id, input)
        : await state.renameTopic(editing.id, input.name);
    if (saved) setEditing(null);
  }
  async function confirmDelete() {
    if (!deleting) return;
    if (deleting.level === "CONCEPT") await state.deleteConcept(deleting.id);
    else await state.deleteTopic(deleting.id);
    // A refused delete (409) is explained in the panel alert, so the confirmation closes either way.
    setDeleting(null);
  }
  function addRow(level: CurriculumNode["level"], parentId: string | null) {
    if (!editable) return null;
    const open = adding?.level === level && adding.parentId === parentId;
    return open ? (
      <AddForm
        busy={busy}
        fieldError={fieldErrors.find((item) => item.field === "/name")}
        label={`Tên ${LEVEL_LABELS[level]} mới`}
        onCancel={() => setAdding(null)}
        onSubmit={(name) => void submitAdd(name)}
      />
    ) : (
      <button
        className="text-brand hover:bg-brand-soft mt-2 cursor-pointer rounded-md px-2 py-1 text-sm font-semibold"
        onClick={() => startAdding({ level, parentId })}
        type="button"
      >
        + Thêm {LEVEL_LABELS[level]}
      </button>
    );
  }
  function actions(node: CurriculumNode) {
    if (!editable) return null;
    return (
      <span className="ml-auto flex shrink-0 gap-1">
        <button
          aria-label={`Sửa ${LEVEL_LABELS[node.level]} ${node.name}`}
          className={iconButton}
          onClick={() => startEditing(node)}
          type="button"
        >
          Sửa
        </button>
        <button
          aria-label={`Xóa ${LEVEL_LABELS[node.level]} ${node.name}`}
          className={`${iconButton} hover:text-danger`}
          onClick={() => setDeleting(node)}
          type="button"
        >
          Xóa
        </button>
      </span>
    );
  }

  return (
    <Dialog title={current.name} panel onClose={onClose} busy={busy}>
      <p className="text-muted">
        {current.gradeLevel}
        {current.framework && ` · ${current.framework}`}
        {current.status === "ARCHIVED" && " · Đã lưu trữ, chỉ xem"}
      </p>
      {error && !editing && (
        <p className="bg-danger-soft text-danger mt-4 rounded-md p-3" role="alert">
          {error}
        </p>
      )}
      {loading && !tree ? (
        <p className="mt-6" role="status">
          Đang tải cây chương trình…
        </p>
      ) : tree && !tree.chapters.length ? (
        <p className="border-line text-muted mt-6 rounded-xl border p-6">Môn này chưa có chương.</p>
      ) : (
        <ol aria-label="Cây chương trình" className="mt-6 grid gap-4">
          {tree?.chapters.map((chapter) => (
            <li className="border-line rounded-xl border p-4" key={chapter.id}>
              <NodeRow>
                <h3 className="font-bold">{chapter.name}</h3>
                {actions({ level: "CHAPTER", id: chapter.id, name: chapter.name })}
              </NodeRow>
              <ol className="border-line ml-3 mt-2 grid gap-2 border-l pl-4">
                {chapter.lessons.map((lesson) => (
                  <li key={lesson.id}>
                    <NodeRow>
                      <span className="font-semibold">{lesson.name}</span>
                      {actions({ level: "LESSON", id: lesson.id, name: lesson.name })}
                    </NodeRow>
                    <ul className="ml-3 grid gap-1 pl-4">
                      {lesson.concepts.map((concept) => (
                        <li key={concept.id}>
                          <NodeRow>
                            <span className="min-w-0">
                              {concept.name}
                              {concept.description && (
                                <span className="text-muted block text-sm">
                                  {concept.description}
                                </span>
                              )}
                            </span>
                            {actions({
                              level: "CONCEPT",
                              id: concept.id,
                              name: concept.name,
                              description: concept.description,
                            })}
                          </NodeRow>
                        </li>
                      ))}
                    </ul>
                    <div className="ml-7">{addRow("CONCEPT", lesson.id)}</div>
                  </li>
                ))}
              </ol>
              <div className="ml-7">{addRow("LESSON", chapter.id)}</div>
            </li>
          ))}
        </ol>
      )}
      {tree && addRow("CHAPTER", null)}
      <AnimatePresence>
        {editing && (
          <CurriculumNodeDialog
            busy={busy}
            error={error}
            fieldErrors={fieldErrors}
            node={editing}
            onCancel={() => setEditing(null)}
            onSave={(input) => void save(input)}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {deleting && (
          <ConfirmDialog
            title={`Xóa ${LEVEL_LABELS[deleting.level]} ${deleting.name}?`}
            description="Chỉ xóa được khi không còn nội dung bên trong và không được câu hỏi nào sử dụng."
            confirmLabel="Xóa"
            warning
            busy={busy}
            onCancel={() => setDeleting(null)}
            onConfirm={() => void confirmDelete()}
          />
        )}
      </AnimatePresence>
    </Dialog>
  );
}

function NodeRow({ children }: { children: ReactNode }) {
  return <div className="hover:bg-app flex items-start gap-2 rounded-md px-2 py-1">{children}</div>;
}

function AddForm({
  label,
  busy,
  fieldError,
  onSubmit,
  onCancel,
}: {
  label: string;
  busy: boolean;
  fieldError?: ApiFieldError;
  onSubmit: (name: string) => void;
  onCancel: () => void;
}) {
  function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    onSubmit(String(new FormData(event.currentTarget).get("name") ?? ""));
  }
  return (
    <form className="mt-2 flex flex-wrap items-start gap-2" onSubmit={submit}>
      <span className="min-w-48 flex-1">
        <input
          aria-describedby={fieldError ? "add-node-error" : undefined}
          aria-invalid={Boolean(fieldError)}
          aria-label={label}
          autoFocus
          className="border-line bg-paper focus:border-brand w-full rounded-md border px-3 py-2 outline-none"
          maxLength={160}
          name="name"
          placeholder={label}
          required
        />
        {fieldError && (
          <span className="text-danger mt-1 block text-sm" id="add-node-error">
            {fieldError.message}
          </span>
        )}
      </span>
      <button
        className="bg-brand cursor-pointer rounded-md px-3 py-2 font-semibold text-white disabled:opacity-60"
        disabled={busy}
        type="submit"
      >
        {busy ? "Đang lưu…" : "Thêm"}
      </button>
      <button
        className="border-line hover:bg-app cursor-pointer rounded-md border px-3 py-2 font-semibold"
        onClick={onCancel}
        type="button"
      >
        Hủy
      </button>
    </form>
  );
}

const iconButton =
  "text-muted hover:bg-paper hover:text-ink cursor-pointer rounded-md px-2 py-1 text-sm font-semibold";
