import {
  useEffect,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode,
  type SyntheticEvent,
} from "react";
import { AnimatePresence } from "framer-motion";
import type { LoginSession } from "@teachmate/auth";
import type { ApiFieldError } from "@teachmate/api-client";
import { ConfirmDialog, Dialog } from "@teachmate/ui";
import type { Concept, ConceptLink, Subject } from "./api";
import { CurriculumNodeDialog } from "./CurriculumNodeDialog";
import { LEVELS, type CurriculumNode, type ParentOption } from "./nodeLabels";
import { useSubjectTree } from "./useSubjectTree";
import { CurriculumHistory } from "./CurriculumHistory";
import { ConceptPrerequisites, type PrerequisiteTarget } from "./ConceptPrerequisites";
import type { CurriculumHistoryTarget } from "./useCurriculumChanges";

type Level = CurriculumNode["level"];
type Adding = { level: Level; parentId: string | null; parentName?: string };
type Deleting = CurriculumNode & { status?: Concept["status"] };

export function SubjectTree({
  session,
  tenantId,
  subject,
  canAuthor,
  onOpenPlatform,
  onClose,
}: {
  session: LoginSession;
  tenantId: string;
  subject: Subject;
  canAuthor: boolean;
  onOpenPlatform?: (link: ConceptLink) => void;
  onClose: () => void;
}) {
  const state = useSubjectTree(session, tenantId, subject.id);
  const { tree, loading, busy, error, fieldErrors } = state;
  const [adding, setAdding] = useState<Adding | null>(null);
  const [editing, setEditing] = useState<CurriculumNode | null>(null);
  const [deleting, setDeleting] = useState<Deleting | null>(null);
  const [suggestArchive, setSuggestArchive] = useState(false);
  const [history, setHistory] = useState<CurriculumHistoryTarget | null>(null);
  const [prerequisites, setPrerequisites] = useState<PrerequisiteTarget | null>(null);
  const [notice, setNotice] = useState("");
  const [showArchived, setShowArchived] = useState(false);
  const archiveFilter = useRef<HTMLInputElement>(null);
  const archiveConfirm = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (suggestArchive && !busy) archiveConfirm.current?.focus();
  }, [suggestArchive, busy]);
  const current = tree?.subject ?? subject;
  const editable = canAuthor && current.status === "ACTIVE";
  const chapterOptions: ParentOption[] =
    tree?.chapters.map((chapter) => ({ id: chapter.id, label: chapter.name })) ?? [];
  const lessonOptions: ParentOption[] =
    tree?.chapters.flatMap((chapter) =>
      chapter.lessons.map((lesson) => ({
        id: lesson.id,
        label: `${chapter.name} › ${lesson.name}`,
      })),
    ) ?? [];

  /** Every change reports its outcome in words, so the teacher never has to guess if it saved. */
  async function perform(action: () => Promise<boolean>, success: string) {
    setNotice("");
    const saved = await action();
    if (saved) setNotice(success);
    return saved;
  }
  function startAdding(next: Adding) {
    state.clearErrors();
    setNotice("");
    setAdding(next);
  }
  function startEditing(node: CurriculumNode) {
    state.clearErrors();
    setNotice("");
    setEditing(node);
  }
  function submitAdd(name: string) {
    if (!adding) return Promise.resolve(false);
    const { level, parentId } = adding;
    return perform(
      () =>
        level === "CONCEPT"
          ? state.addConcept(parentId ?? "", name)
          : state.addTopic(parentId, name),
      `Đã thêm ${LEVELS[level].label} “${name.trim()}”. Bạn có thể nhập tiếp hoặc bấm “Xong”.`,
    );
  }
  async function save(input: { name: string; description: string; parentId: string }) {
    if (!editing) return;
    const { name, description, parentId } = input;
    // The server ignores an unchanged parent, so it is always sent along with the edit.
    const saved = await perform(
      () =>
        editing.level === "CONCEPT"
          ? state.updateConcept(editing.id, { name, description, lessonId: parentId })
          : state.updateTopic(editing.id, {
              name,
              parentId: editing.level === "LESSON" ? parentId : undefined,
            }),
      `Đã lưu thay đổi cho ${LEVELS[editing.level].label} “${name.trim()}”.`,
    );
    if (saved) setEditing(null);
  }
  async function confirmDelete() {
    if (!deleting) return;
    const { level, id, name } = deleting;
    let inUse = false;
    await perform(
      () =>
        level === "CONCEPT"
          ? state.deleteConcept(id, () => {
              if (deleting.status === "ARCHIVED") return;
              inUse = true;
              setSuggestArchive(true);
              state.clearErrors();
            })
          : state.deleteTopic(id),
      `Đã xóa ${LEVELS[level].label} “${name}”.`,
    );
    if (!inUse) setDeleting(null);
  }
  async function archiveInstead() {
    if (!deleting) return;
    const saved = await perform(
      () => state.archiveConcept(deleting.id),
      `Đã ẩn “${deleting.name}”.`,
    );
    if (saved) setDeleting(null);
  }
  function startDeleting(node: CurriculumNode, status?: Concept["status"]) {
    state.clearErrors();
    setNotice("");
    setSuggestArchive(false);
    setDeleting({ ...node, status });
  }

  function addArea(level: Level, parentId: string | null, parentName?: string) {
    if (!editable) return null;
    const open = adding?.level === level && adding.parentId === parentId;
    const target = parentName ? ` vào “${parentName}”` : "";
    return open ? (
      <AddForm
        busy={busy}
        fieldError={fieldErrors.find((item) => item.field === "/name")}
        level={level}
        title={`Thêm ${LEVELS[level].label}${target}`}
        onDone={() => setAdding(null)}
        onSubmit={submitAdd}
      />
    ) : (
      <button
        className="border-line text-brand hover:border-brand hover:bg-brand-soft mt-3 flex min-h-11 w-full cursor-pointer items-center gap-2 rounded-lg border border-dashed px-4 py-2 text-left font-semibold"
        onClick={() => startAdding({ level, parentId, parentName })}
        type="button"
      >
        <span aria-hidden="true" className="text-lg leading-none">
          +
        </span>
        Thêm {LEVELS[level].label}
        {target}
      </button>
    );
  }
  function nodeRow(
    node: CurriculumNode,
    siblingIds: string[],
    reorder: (ids: string[]) => Promise<boolean>,
    content: ReactNode,
    options?: { status: Concept["status"]; visibleIds: string[] },
  ) {
    const visibleIds = options?.visibleIds ?? siblingIds;
    const index = visibleIds.indexOf(node.id);
    const archived = options?.status === "ARCHIVED";
    const label = `${LEVELS[node.level].label} “${node.name}”`;
    function move(offset: -1 | 1) {
      const ids = [...siblingIds];
      const from = ids.indexOf(node.id);
      const to = ids.indexOf(visibleIds[index + offset]);
      [ids[from], ids[to]] = [ids[to], ids[from]];
      void perform(() => reorder(ids), `Đã đổi vị trí ${label}.`);
    }
    return (
      <div className="flex flex-wrap items-start gap-x-3 gap-y-2">
        <span
          className={`mt-0.5 shrink-0 rounded-full px-2.5 py-0.5 text-xs font-bold ${levelBadge[node.level]}`}
        >
          {LEVELS[node.level].badge}
        </span>
        <div className={`min-w-0 flex-1 basis-48 ${archived ? "text-muted" : ""}`}>
          {content}
          {archived && (
            <span className="bg-app text-muted ml-2 rounded px-2 py-1 text-xs font-semibold">
              Đã ẩn
            </span>
          )}
        </div>
        {node.level === "CONCEPT" && (
          <ActionButton
            ariaLabel={`Tiên quyết “${node.name}”`}
            disabled={busy}
            onClick={() =>
              setPrerequisites({
                id: node.id,
                name: node.name,
                subjectId: current.id,
                status: options?.status,
                subjectStatus: current.status,
              })
            }
          >
            Tiên quyết
          </ActionButton>
        )}
        {node.level === "CONCEPT" && (
          <ActionButton
            ariaLabel={`Lịch sử thay đổi “${node.name}”`}
            disabled={busy}
            onClick={() => setHistory({ nodeType: "CONCEPT", id: node.id, name: node.name })}
          >
            Lịch sử
          </ActionButton>
        )}
        {editable && (
          <div className="flex flex-wrap gap-1.5">
            <ActionButton
              ariaLabel={`Đưa ${label} lên trên`}
              disabled={busy || index === 0}
              onClick={() => move(-1)}
            >
              ↑ Lên
            </ActionButton>
            <ActionButton
              ariaLabel={`Đưa ${label} xuống dưới`}
              disabled={busy || index === visibleIds.length - 1}
              onClick={() => move(1)}
            >
              ↓ Xuống
            </ActionButton>
            {!archived && (
              <ActionButton
                ariaLabel={`Sửa ${label}`}
                disabled={busy}
                onClick={() => startEditing(node)}
              >
                Sửa
              </ActionButton>
            )}
            {node.level === "CONCEPT" && (
              <ActionButton
                ariaLabel={`${archived ? "Hiện lại" : "Ẩn khỏi chương trình"} “${node.name}”`}
                disabled={busy}
                onClick={() => {
                  void perform(
                    () =>
                      archived ? state.restoreConcept(node.id) : state.archiveConcept(node.id),
                    `Đã ${archived ? "hiện lại" : "ẩn"} “${node.name}”.`,
                  ).then((saved) => {
                    if (saved && !archived && !showArchived) archiveFilter.current?.focus();
                  });
                }}
              >
                {archived ? "Hiện lại" : "Ẩn khỏi chương trình"}
              </ActionButton>
            )}
            <ActionButton
              ariaLabel={`Xóa ${label}`}
              danger
              disabled={busy}
              onClick={() => startDeleting(node, options?.status)}
            >
              Xóa
            </ActionButton>
          </div>
        )}
      </div>
    );
  }

  return (
    <Dialog title={current.name} panel onClose={onClose} busy={busy}>
      <p className="text-muted">
        {current.gradeLevel}
        {current.framework && ` · ${current.framework}`}
      </p>
      <div className="mt-4">
        <ActionButton
          ariaLabel="Lịch sử thay đổi"
          disabled={busy}
          onClick={() => setHistory({ nodeType: "SUBJECT", id: subject.id, name: current.name })}
        >
          Lịch sử thay đổi
        </ActionButton>
      </div>
      <label className="text-muted mt-4 flex cursor-pointer items-center gap-2 text-sm">
        <input
          ref={archiveFilter}
          type="checkbox"
          checked={showArchived}
          onChange={(event) => setShowArchived(event.target.checked)}
        />
        Hiện cả khái niệm đã ẩn
      </label>
      {current.status === "ARCHIVED" ? (
        <p className="bg-app text-muted mt-4 rounded-md p-3">
          Môn này đã được lưu trữ nên chỉ xem được, không thể thêm hoặc sửa.
        </p>
      ) : (
        editable && (
          <p className="text-muted mt-4 text-sm leading-6">
            Chương trình gồm 3 cấp: <strong className="text-ink">Chương</strong> →{" "}
            <strong className="text-ink">Bài học</strong> →{" "}
            <strong className="text-ink">Khái niệm</strong>. Dùng nút “Lên”, “Xuống” để đổi thứ tự,
            nút “Sửa” để đổi tên hoặc chuyển sang chỗ khác.
          </p>
        )
      )}
      {error && !editing && !deleting && (
        <p className="bg-danger-soft text-danger mt-4 rounded-md p-3" role="alert">
          {error}
        </p>
      )}
      {notice && !error && (
        <p className="border-success/30 text-success mt-4 rounded-md border p-3" role="status">
          ✓ {notice}
        </p>
      )}
      {loading && !tree ? (
        <p className="mt-6" role="status">
          Đang tải chương trình…
        </p>
      ) : tree && !tree.chapters.length ? (
        <div className="border-line mt-6 rounded-xl border border-dashed p-6 text-center">
          <p className="font-semibold">Môn này chưa có chương nào.</p>
          {editable && (
            <p className="text-muted mt-1 text-sm">
              Bắt đầu bằng cách bấm “Thêm chương” ở bên dưới.
            </p>
          )}
        </div>
      ) : (
        <ol aria-label="Cây chương trình" className="mt-6 grid gap-4">
          {tree?.chapters.map((chapter) => (
            <li className="border-line bg-paper rounded-xl border p-4" key={chapter.id}>
              {nodeRow(
                { level: "CHAPTER", id: chapter.id, name: chapter.name },
                tree.chapters.map((item) => item.id),
                (ids) => state.reorderTopics(null, ids),
                <h3 className="text-lg font-bold">{chapter.name}</h3>,
              )}
              <ol className="border-line ml-2 mt-3 grid gap-3 border-l-2 pl-4">
                {chapter.lessons.map((lesson) => (
                  <li key={lesson.id}>
                    {nodeRow(
                      { level: "LESSON", id: lesson.id, name: lesson.name, parentId: chapter.id },
                      chapter.lessons.map((item) => item.id),
                      (ids) => state.reorderTopics(chapter.id, ids),
                      <span className="font-semibold">{lesson.name}</span>,
                    )}
                    <ul className="border-line ml-2 mt-2 grid gap-2 border-l-2 border-dotted pl-4">
                      {lesson.concepts
                        .filter((concept) => showArchived || concept.status !== "ARCHIVED")
                        .map((concept) => (
                          <li key={concept.id}>
                            {nodeRow(
                              {
                                level: "CONCEPT",
                                id: concept.id,
                                name: concept.name,
                                description: concept.description,
                                parentId: lesson.id,
                              },
                              lesson.concepts.map((item) => item.id),
                              (ids) => state.reorderConcepts(lesson.id, ids),
                              <>
                                <span>{concept.name}</span>
                                {concept.description && (
                                  <span className="text-muted block text-sm">
                                    {concept.description}
                                  </span>
                                )}
                              </>,
                              {
                                status: concept.status,
                                visibleIds: lesson.concepts
                                  .filter((item) => showArchived || item.status !== "ARCHIVED")
                                  .map((item) => item.id),
                              },
                            )}
                          </li>
                        ))}
                    </ul>
                    {!showArchived &&
                      lesson.concepts.some((item) => item.status === "ARCHIVED") && (
                        <p className="text-muted ml-6 mt-2 text-sm">
                          Bài này có khái niệm đã ẩn.{" "}
                          <button
                            type="button"
                            className="text-brand underline"
                            onClick={() => {
                              setShowArchived(true);
                              archiveFilter.current?.focus();
                            }}
                          >
                            Hiện cả khái niệm đã ẩn
                          </button>
                        </p>
                      )}
                    <div className="ml-6">{addArea("CONCEPT", lesson.id, lesson.name)}</div>
                  </li>
                ))}
              </ol>
              <div className="ml-6">{addArea("LESSON", chapter.id, chapter.name)}</div>
            </li>
          ))}
        </ol>
      )}
      {tree && addArea("CHAPTER", null)}
      <AnimatePresence>
        {prerequisites && tree && (
          <ConceptPrerequisites
            key={`${tenantId}:${session.user.id}:${prerequisites.id}`}
            session={session}
            tenantId={tenantId}
            target={prerequisites}
            lessons={tree.chapters.flatMap((c) => c.lessons)}
            lessonsSubjectId={current.id}
            canAuthor={editable}
            onNavigate={(link) =>
              setPrerequisites({ ...link, subjectId: link.subjectId ?? prerequisites.subjectId })
            }
            onOpenPlatform={
              onOpenPlatform
                ? (link) => {
                    setPrerequisites(null);
                    onClose();
                    onOpenPlatform(link);
                  }
                : undefined
            }
            onClose={() => setPrerequisites(null)}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {history && (
          <CurriculumHistory
            key={`${history.nodeType}:${history.id}`}
            session={session}
            tenantId={tenantId}
            target={history}
            onClose={() => setHistory(null)}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {editing && (
          <CurriculumNodeDialog
            busy={busy}
            error={error}
            fieldErrors={fieldErrors}
            node={editing}
            parents={editing.level === "CONCEPT" ? lessonOptions : chapterOptions}
            onCancel={() => setEditing(null)}
            onSave={(input) => void save(input)}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {deleting && (
          <ConfirmDialog
            title={
              suggestArchive
                ? `Không thể xóa khái niệm “${deleting.name}”`
                : `Xóa ${LEVELS[deleting.level].label} “${deleting.name}”?`
            }
            description={
              suggestArchive
                ? "Khái niệm này đang được dùng nên không thể xóa. Bạn có thể ẩn để không dùng cho câu hỏi và đề mới; đề và báo cáo cũ giữ nguyên."
                : `${LEVELS[deleting.level].deleteRule} Sau khi xóa sẽ không khôi phục được.`
            }
            confirmLabel={
              suggestArchive ? "Ẩn khỏi chương trình" : `Xóa ${LEVELS[deleting.level].label}`
            }
            warning={!suggestArchive}
            busy={busy}
            fallbackFocusRef={archiveFilter}
            confirmButtonRef={archiveConfirm}
            onCancel={() => {
              setDeleting(null);
              state.clearErrors();
            }}
            onConfirm={() => void (suggestArchive ? archiveInstead() : confirmDelete())}
          >
            {suggestArchive && (
              <p className="text-danger mt-3" role="alert">
                {error || `Không thể xóa khái niệm “${deleting.name}” vì đang được sử dụng.`}
              </p>
            )}
          </ConfirmDialog>
        )}
      </AnimatePresence>
    </Dialog>
  );
}

function ActionButton({
  ariaLabel,
  danger = false,
  disabled,
  onClick,
  children,
}: {
  ariaLabel: string;
  danger?: boolean;
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      aria-label={ariaLabel}
      className={`border-line bg-paper min-h-10 cursor-pointer rounded-md border px-3 text-sm font-semibold disabled:cursor-not-allowed disabled:opacity-40 ${danger ? "text-danger enabled:hover:border-danger/40 enabled:hover:bg-danger-soft" : "text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft"}`}
      disabled={disabled}
      onClick={onClick}
      title={ariaLabel}
      type="button"
    >
      {children}
    </button>
  );
}

function AddForm({
  level,
  title,
  busy,
  fieldError,
  onSubmit,
  onDone,
}: {
  level: Level;
  title: string;
  busy: boolean;
  fieldError?: ApiFieldError;
  onSubmit: (name: string) => Promise<boolean>;
  onDone: () => void;
}) {
  const inputId = `add-${level.toLowerCase()}-name`;
  async function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = event.currentTarget;
    // The form stays open after a save so several items can be typed in a row.
    if (await onSubmit(String(new FormData(form).get("name") ?? ""))) {
      form.reset();
      form.querySelector("input")?.focus();
    }
  }
  function closeOnEscape(event: KeyboardEvent<HTMLFormElement>) {
    if (event.key !== "Escape") return;
    event.preventDefault();
    event.stopPropagation();
    onDone();
  }
  return (
    <form
      aria-label={title}
      className="border-brand/40 bg-brand-soft/40 mt-3 rounded-lg border p-4"
      onKeyDown={closeOnEscape}
      onSubmit={(event) => void submit(event)}
    >
      <p className="font-semibold">{title}</p>
      <p className="text-muted mt-1 text-sm">{LEVELS[level].hint}</p>
      <label className="mt-3 block text-sm font-semibold" htmlFor={inputId}>
        Tên {LEVELS[level].label}
      </label>
      <input
        aria-describedby={fieldError ? `${inputId}-error` : undefined}
        aria-invalid={Boolean(fieldError)}
        autoFocus
        className="border-line bg-paper focus:border-brand mt-1 min-h-11 w-full rounded-md border px-3 py-2 outline-none"
        id={inputId}
        maxLength={160}
        name="name"
        placeholder={LEVELS[level].example}
        required
      />
      {fieldError && (
        <p className="text-danger mt-1 text-sm" id={`${inputId}-error`}>
          {fieldError.message}
        </p>
      )}
      <div className="mt-3 flex flex-wrap gap-2">
        <button
          className="bg-brand min-h-11 cursor-pointer rounded-md px-4 font-semibold text-white enabled:hover:brightness-95 disabled:cursor-wait disabled:opacity-60"
          disabled={busy}
          type="submit"
        >
          {busy ? "Đang lưu…" : `Lưu ${LEVELS[level].label}`}
        </button>
        <button
          className="border-line bg-paper hover:bg-app min-h-11 cursor-pointer rounded-md border px-4 font-semibold"
          onClick={onDone}
          type="button"
        >
          Xong
        </button>
      </div>
    </form>
  );
}

const levelBadge: Record<Level, string> = {
  CHAPTER: "bg-brand text-white",
  LESSON: "bg-brand-soft text-brand",
  CONCEPT: "bg-app text-muted",
};
