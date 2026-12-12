import { useEffect, useRef, useState, type ReactNode } from "react";
import { AnimatePresence } from "framer-motion";
import { ConfirmDialog } from "@teachmate/ui";
import type { DraftConcept, DraftTree } from "./api";
import { InlineName } from "./InlineName";
import { ConceptPrerequisites } from "./ConceptPrerequisites";
import { LEVEL_LABEL, type DraftCurriculum, type DraftLevel } from "./useDraftCurriculum";

type Editing =
  { mode: "add"; level: DraftLevel; parentId: string | null } | { mode: "rename"; id: string };
type Place = { parentId: string | null; siblingIds: string[] };
type Target = { level: DraftLevel; id: string; name: string };

const EXAMPLES: Record<DraftLevel, string> = {
  CHAPTER: "Ví dụ: Nguyên hàm. Tích phân",
  LESSON: "Ví dụ: Tích phân",
  CONCEPT: "Ví dụ: Công thức Newton – Leibniz",
};
const DELETE_RULES: Record<DraftLevel, string> = {
  CHAPTER: "Chỉ xóa được khi chương không còn bài nào bên trong.",
  LESSON: "Chỉ xóa được khi bài không còn kiến thức nào.",
  CONCEPT: "Nếu kiến thức đang được dùng trong câu hỏi thì không xóa được; khi đó hãy bấm “Ẩn”.",
};

export function DraftOutline({ tree, draft }: { tree: DraftTree; draft: DraftCurriculum }) {
  // Only the first chapter starts open; chapters added later open so lessons can follow at once.
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(
    () => new Set(tree.chapters.slice(1).map((chapter) => chapter.id)),
  );
  const [editing, setEditing] = useState<Editing | null>(null);
  const [deleting, setDeleting] = useState<Target | null>(null);
  const [prerequisites, setPrerequisites] = useState<{
    id: string;
    name: string;
    subjectId: string;
    status?: DraftConcept["status"];
  } | null>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const returnFocus = useRef("");
  // Moving re-inserts the row, so focus is put back on its button once the new order arrives.
  const focusAfterReload = useRef<string[]>([]);
  useEffect(() => {
    if (editing || !returnFocus.current) return;
    document.getElementById(returnFocus.current)?.focus();
    returnFocus.current = "";
  }, [editing]);
  useEffect(() => {
    const target = focusAfterReload.current
      .map((id) => document.getElementById(id))
      .find((element) => element instanceof HTMLButtonElement && !element.disabled);
    target?.focus();
    focusAfterReload.current = [];
  }, [tree]);

  function open(next: Editing, triggerId: string) {
    draft.clearMessages();
    returnFocus.current = triggerId;
    setEditing(next);
  }
  function toggle(id: string) {
    setCollapsed((current) => {
      const next = new Set(current);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }
  function move(target: Target, place: Place, offset: -1 | 1) {
    const [first, second] = offset < 0 ? ["up", "down"] : ["down", "up"];
    void draft
      .move(target.level, target, place.parentId, place.siblingIds, offset)
      .then((saved) => {
        if (saved) focusAfterReload.current = [`${first}-${target.id}`, `${second}-${target.id}`];
      });
  }

  function nameRow(target: Target, display: ReactNode, place: Place, archived = false) {
    const { level, id, name } = target;
    if (editing?.mode === "rename" && editing.id === id)
      return (
        <InlineName
          busy={draft.busy}
          initial={name}
          label={`Đổi tên ${LEVEL_LABEL[level]}`}
          onDone={() => setEditing(null)}
          onSave={(value) => draft.rename(level, id, value)}
          submitLabel="Lưu tên"
        />
      );
    const label = `${LEVEL_LABEL[level]} “${name}”`;
    const index = place.siblingIds.indexOf(id);
    return (
      <div className="flex flex-wrap items-center gap-2">
        <div className={`min-w-0 flex-1 basis-48 ${archived ? "text-muted" : ""}`}>
          {display}
          {archived && (
            <span className="bg-app ml-2 rounded px-2 py-0.5 text-sm font-semibold">
              Đang ẩn – giáo viên không thấy
            </span>
          )}
        </div>
        <div className="flex flex-wrap gap-1.5">
          {level === "CONCEPT" && (
            <RowButton
              id={`prerequisites-${id}`}
              label={`Tiên quyết “${name}”`}
              disabled={draft.busy}
              onClick={() =>
                setPrerequisites({
                  id,
                  name,
                  subjectId: tree.subject.id,
                  status: archived ? "ARCHIVED" : "ACTIVE",
                })
              }
            >
              Tiên quyết
            </RowButton>
          )}
          <RowButton
            disabled={draft.busy || index === 0}
            id={`up-${id}`}
            label={`Đưa ${label} lên trên`}
            onClick={() => move(target, place, -1)}
          >
            ↑ Lên
          </RowButton>
          <RowButton
            disabled={draft.busy || index === place.siblingIds.length - 1}
            id={`down-${id}`}
            label={`Đưa ${label} xuống dưới`}
            onClick={() => move(target, place, 1)}
          >
            ↓ Xuống
          </RowButton>
          {!archived && (
            <RowButton
              disabled={draft.busy}
              id={`rename-${id}`}
              label={`Đổi tên ${label}`}
              onClick={() => open({ mode: "rename", id }, `rename-${id}`)}
            >
              Đổi tên
            </RowButton>
          )}
          {level === "CONCEPT" && (
            <RowButton
              disabled={draft.busy}
              id={`hide-${id}`}
              label={archived ? `Hiện lại ${label}` : `Ẩn ${label} khỏi giáo viên`}
              onClick={() => void draft.setHidden(id, name, !archived)}
            >
              {archived ? "Hiện lại" : "Ẩn"}
            </RowButton>
          )}
          <RowButton
            danger
            disabled={draft.busy}
            id={`delete-${id}`}
            label={`Xóa ${label}`}
            onClick={() => {
              draft.clearMessages();
              setDeleting(target);
            }}
          >
            Xóa
          </RowButton>
        </div>
      </div>
    );
  }

  function addArea(level: DraftLevel, parentId: string | null, parentName?: string) {
    const triggerId = `add-${level}-${parentId ?? "root"}`;
    const target = parentName ? ` vào “${parentName}”` : "";
    if (editing?.mode === "add" && editing.level === level && editing.parentId === parentId)
      return (
        <InlineName
          busy={draft.busy}
          keepOpen
          label={`Thêm ${LEVEL_LABEL[level]}${target}`}
          onDone={() => setEditing(null)}
          onSave={(value) => draft.add(level, parentId, value)}
          placeholder={EXAMPLES[level]}
          submitLabel={`Lưu ${LEVEL_LABEL[level]}`}
        />
      );
    return (
      <button
        aria-label={`Thêm ${LEVEL_LABEL[level]}${target}`}
        className="border-line text-brand hover:border-brand hover:bg-brand-soft mt-2 flex min-h-11 w-full items-center gap-2 rounded-lg border border-dashed px-4 text-left font-semibold"
        id={triggerId}
        onClick={() => open({ mode: "add", level, parentId }, triggerId)}
        type="button"
      >
        <span aria-hidden="true">+</span> Thêm {LEVEL_LABEL[level]}
      </button>
    );
  }

  const chapterIds = tree.chapters.map((chapter) => chapter.id);
  return (
    <section aria-labelledby="draft-subject-title" className="mt-6">
      <h2 className="text-2xl font-bold" id="draft-subject-title" ref={heading} tabIndex={-1}>
        {tree.subject.name}
      </h2>
      <p className="text-muted mt-1">
        {[tree.subject.gradeLevel, tree.subject.framework].filter(Boolean).join(" · ")}
      </p>
      {!tree.chapters.length && (
        <p className="border-line text-muted mt-4 rounded-xl border border-dashed p-6 text-center">
          Môn này chưa có chương nào. Bấm “Thêm chương” để bắt đầu.
        </p>
      )}
      <ol aria-label={`Các chương của môn ${tree.subject.name}`} className="mt-4 grid gap-3">
        {tree.chapters.map((chapter, c) => {
          const open = !collapsed.has(chapter.id);
          const panelId = `draft-chapter-${chapter.id}`;
          const lessonIds = chapter.lessons.map((lesson) => lesson.id);
          return (
            <li className="border-line bg-paper rounded-xl border p-4" key={chapter.id}>
              {nameRow(
                { level: "CHAPTER", id: chapter.id, name: chapter.name },
                <button
                  aria-controls={panelId}
                  aria-expanded={open}
                  className="hover:bg-app flex min-h-11 w-full items-start gap-3 rounded-lg p-1 text-left"
                  onClick={() => toggle(chapter.id)}
                  type="button"
                >
                  <span aria-hidden="true" className="text-brand w-4 text-xl leading-6">
                    {open ? "−" : "+"}
                  </span>
                  <span className="min-w-0">
                    <span className="text-muted block text-sm font-bold">Chương {c + 1}</span>
                    <span className="block text-lg font-bold">{chapter.name}</span>
                  </span>
                </button>,
                { parentId: null, siblingIds: chapterIds },
              )}
              <div className="mt-3 pl-2 sm:pl-7" hidden={!open} id={panelId}>
                <ol className="grid gap-4">
                  {chapter.lessons.map((lesson, l) => (
                    <li className="border-line border-l-2 pl-4" key={lesson.id}>
                      {nameRow(
                        { level: "LESSON", id: lesson.id, name: lesson.name },
                        <p className="font-semibold">
                          <span className="text-muted">Bài {l + 1}. </span>
                          {lesson.name}
                        </p>,
                        { parentId: chapter.id, siblingIds: lessonIds },
                      )}
                      <ul className="mt-2 grid gap-2 pl-2 sm:pl-4">
                        {lesson.concepts.map((concept) => (
                          <li key={concept.id}>
                            {nameRow(
                              { level: "CONCEPT", id: concept.id, name: concept.name },
                              concept.name,
                              {
                                parentId: lesson.id,
                                siblingIds: lesson.concepts.map((item) => item.id),
                              },
                              concept.status === "ARCHIVED",
                            )}
                          </li>
                        ))}
                        {!lesson.concepts.length && (
                          <li className="text-muted text-sm">Chưa có kiến thức nào.</li>
                        )}
                      </ul>
                      <div className="pl-2 sm:pl-4">
                        {addArea("CONCEPT", lesson.id, lesson.name)}
                      </div>
                    </li>
                  ))}
                </ol>
                {addArea("LESSON", chapter.id, chapter.name)}
              </div>
            </li>
          );
        })}
      </ol>
      {addArea("CHAPTER", null)}
      <AnimatePresence>
        {prerequisites && (
          <ConceptPrerequisites
            key={prerequisites.id}
            api={draft.api}
            target={prerequisites}
            lessons={tree.chapters.flatMap((c) => c.lessons)}
            canAuthor={tree.subject.status === "ACTIVE"}
            onNavigate={(link) => setPrerequisites({ ...link, subjectId: tree.subject.id })}
            onClose={() => setPrerequisites(null)}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {deleting && (
          <ConfirmDialog
            busy={draft.busy}
            confirmLabel={`Xóa ${LEVEL_LABEL[deleting.level]}`}
            description={`${DELETE_RULES[deleting.level]} Giáo viên vẫn thấy mục này cho tới lần phát hành tới.`}
            fallbackFocusRef={heading}
            onCancel={() => setDeleting(null)}
            // The outcome, including why a delete was refused, is reported by the page notice.
            onConfirm={() =>
              void draft
                .remove(deleting.level, deleting.id, deleting.name)
                .then(() => setDeleting(null))
            }
            title={`Xóa ${LEVEL_LABEL[deleting.level]} “${deleting.name}”?`}
            warning
          />
        )}
      </AnimatePresence>
    </section>
  );
}

function RowButton({
  id,
  label,
  danger = false,
  disabled,
  onClick,
  children,
}: {
  id: string;
  label: string;
  danger?: boolean;
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      aria-label={label}
      className={`border-line bg-paper min-h-11 rounded-md border px-3 text-sm font-semibold disabled:cursor-not-allowed disabled:opacity-50 ${danger ? "text-danger enabled:hover:border-danger/40 enabled:hover:bg-danger-soft" : "text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft"}`}
      disabled={disabled}
      id={id}
      onClick={onClick}
      title={label}
      type="button"
    >
      {children}
    </button>
  );
}
