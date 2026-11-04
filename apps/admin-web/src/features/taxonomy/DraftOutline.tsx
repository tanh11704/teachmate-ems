import { useEffect, useRef, useState, type ReactNode } from "react";
import type { DraftTree } from "./api";
import { InlineName, secondaryButton } from "./InlineName";
import { LEVEL_LABEL, type DraftCurriculum, type DraftLevel } from "./useDraftCurriculum";

type Editing =
  { mode: "add"; level: DraftLevel; parentId: string | null } | { mode: "rename"; id: string };

const EXAMPLES: Record<DraftLevel, string> = {
  CHAPTER: "Ví dụ: Nguyên hàm. Tích phân",
  LESSON: "Ví dụ: Tích phân",
  CONCEPT: "Ví dụ: Công thức Newton – Leibniz",
};

export function DraftOutline({ tree, draft }: { tree: DraftTree; draft: DraftCurriculum }) {
  // Only the first chapter starts open; chapters added later open so lessons can follow at once.
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(
    () => new Set(tree.chapters.slice(1).map((chapter) => chapter.id)),
  );
  const [editing, setEditing] = useState<Editing | null>(null);
  const returnFocus = useRef("");
  useEffect(() => {
    if (editing || !returnFocus.current) return;
    document.getElementById(returnFocus.current)?.focus();
    returnFocus.current = "";
  }, [editing]);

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

  function nameRow(level: DraftLevel, id: string, name: string, display: ReactNode) {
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
    return (
      <div className="flex flex-wrap items-center gap-2">
        <div className="min-w-0 flex-1 basis-48">{display}</div>
        <button
          aria-label={`Đổi tên ${LEVEL_LABEL[level]} “${name}”`}
          className={`${secondaryButton} text-sm`}
          id={`rename-${id}`}
          onClick={() => open({ mode: "rename", id }, `rename-${id}`)}
          type="button"
        >
          Đổi tên
        </button>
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

  return (
    <section aria-labelledby="draft-subject-title" className="mt-6">
      <h2 className="text-2xl font-bold" id="draft-subject-title">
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
          return (
            <li className="border-line bg-paper rounded-xl border p-4" key={chapter.id}>
              {nameRow(
                "CHAPTER",
                chapter.id,
                chapter.name,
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
              )}
              <div className="mt-3 pl-2 sm:pl-7" hidden={!open} id={panelId}>
                <ol className="grid gap-4">
                  {chapter.lessons.map((lesson, l) => (
                    <li className="border-line border-l-2 pl-4" key={lesson.id}>
                      {nameRow(
                        "LESSON",
                        lesson.id,
                        lesson.name,
                        <p className="font-semibold">
                          <span className="text-muted">Bài {l + 1}. </span>
                          {lesson.name}
                        </p>,
                      )}
                      <ul className="mt-2 grid gap-2 pl-2 sm:pl-4">
                        {lesson.concepts.map((concept) =>
                          concept.status === "ARCHIVED" ? (
                            <li className="text-muted" key={concept.id}>
                              {concept.name}{" "}
                              <span className="bg-app rounded px-2 py-0.5 text-sm font-semibold">
                                Đang ẩn – giáo viên không thấy
                              </span>
                            </li>
                          ) : (
                            <li key={concept.id}>
                              {nameRow("CONCEPT", concept.id, concept.name, concept.name)}
                            </li>
                          ),
                        )}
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
    </section>
  );
}
