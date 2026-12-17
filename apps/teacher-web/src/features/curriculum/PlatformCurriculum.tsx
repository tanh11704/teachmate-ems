import { useEffect, useId, useRef, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Button } from "@teachmate/ui";
import type { PlatformConcept, PlatformConceptLink, PlatformSubject, PlatformTree } from "./api";
import { plain } from "./searchText";
import { usePlatformCurriculum, type PlatformProblem } from "./usePlatformCurriculum";

export function PlatformCurriculum({
  session,
  tenantId,
  focus,
  onCreateOwn,
}: {
  session: LoginSession;
  tenantId: string;
  focus?: { subjectId: string; conceptId: string };
  onCreateOwn: () => void;
}) {
  const [entry] = useState(() => new URLSearchParams(window.location.search));
  const [chosenId, setChosenId] = useState(focus?.subjectId || entry.get("subject") || "");
  const state = usePlatformCurriculum(session, tenantId, chosenId);
  const { subjects, selected, tree } = state;
  return (
    <div className="mt-6">
      <p className="text-muted leading-7">
        Chương trình chuẩn theo GDPT 2018 do TeachMate soạn sẵn. Bạn chỉ xem được, không sửa được.
        Muốn thêm nội dung riêng, hãy dùng tab “Chương trình của tôi”.
      </p>
      {state.listProblem ? (
        <Problem problem={state.listProblem} onRetry={state.retry} />
      ) : state.loadingSubjects ? (
        <p className="mt-6" role="status">
          Đang tải chương trình chuẩn…
        </p>
      ) : !selected ? (
        <div className="border-line bg-paper mt-6 rounded-xl border border-dashed p-8 text-center">
          <p className="text-lg font-semibold">
            Chương trình chuẩn đang được chuẩn bị. Bạn vẫn có thể tự tạo môn học của mình.
          </p>
          <button className={`${primaryButton} mt-5`} onClick={onCreateOwn} type="button">
            Mở “Chương trình của tôi”
          </button>
        </div>
      ) : (
        <>
          <div aria-label="Chọn môn học" className="mt-6 flex flex-wrap gap-3" role="group">
            {subjects.map((subject) => (
              <button
                aria-pressed={subject.id === selected.id}
                className={`wrap-anywhere min-h-11 rounded-xl border px-4 py-3 text-left ${subject.id === selected.id ? "border-brand bg-brand-soft" : "border-line bg-paper hover:border-brand"}`}
                key={subject.id}
                onClick={() => setChosenId(subject.id)}
                type="button"
              >
                <span className="block font-bold">{subject.name}</span>
                <span className="text-muted block text-sm">{subjectDetails(subject)}</span>
              </button>
            ))}
          </div>
          {state.treeProblem ? (
            <Problem problem={state.treeProblem} onRetry={state.retry} />
          ) : state.loadingTree || !tree ? (
            <p className="mt-6" role="status">
              Đang tải môn “{selected.name}”…
            </p>
          ) : (
            <SubjectOutline
              initialConceptId={focus?.conceptId ?? entry.get("concept")}
              key={`${tree.subject.id}:${tree.version}`}
              tree={tree}
            />
          )}
        </>
      )}
    </div>
  );
}

function SubjectOutline({
  tree,
  initialConceptId,
}: {
  tree: PlatformTree;
  initialConceptId: string | null;
}) {
  const [query, setQuery] = useState("");
  const [expanded, setExpanded] = useState<ReadonlySet<string>>(() => {
    const target = tree.chapters.find((chapter) =>
      chapter.lessons.some((lesson) =>
        lesson.concepts.some((concept) => concept.id === initialConceptId),
      ),
    );
    return new Set(target ? [target.id] : tree.chapters.slice(0, 1).map((chapter) => chapter.id));
  });
  const lessons = tree.chapters.flatMap((chapter) => chapter.lessons);
  const conceptCount = lessons.reduce((sum, lesson) => sum + lesson.concepts.length, 0);
  const needle = plain(query);
  const results = needle
    ? tree.chapters.flatMap((chapter, c) =>
        chapter.lessons.flatMap((lesson, l) =>
          lesson.concepts
            .filter((concept) => plain(`${concept.name} ${lesson.name}`).includes(needle))
            .map((concept) => ({
              concept,
              place: `Chương ${c + 1} › Bài ${l + 1}. ${lesson.name}`,
            })),
        ),
      )
    : [];
  function toggle(id: string) {
    setExpanded((current) => {
      const next = new Set(current);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }

  return (
    <section
      aria-labelledby="platform-subject-title"
      className="border-line bg-paper mt-6 rounded-xl border p-5 sm:p-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="wrap-anywhere min-w-0">
          <h2 className="text-2xl font-bold" id="platform-subject-title">
            {tree.subject.name}
          </h2>
          <p className="text-muted mt-1">{subjectDetails(tree.subject)}</p>
        </div>
        <span className="bg-brand rounded-full px-3 py-1 text-sm font-bold text-white">
          Phiên bản {tree.version}
        </span>
      </div>
      <p className="mt-3">
        {tree.chapters.length} chương · {lessons.length} bài học · {conceptCount} khái niệm
      </p>
      <label className="mt-5 block font-semibold" htmlFor="platform-search">
        Tìm bài học hoặc khái niệm
      </label>
      <div className="mt-2 flex flex-wrap gap-2">
        <input
          className="border-line bg-paper focus:border-brand min-h-11 min-w-0 flex-1 basis-56 rounded-md border px-4 outline-none"
          id="platform-search"
          onChange={(event) => setQuery(event.target.value)}
          placeholder="Ví dụ: đạo hàm (gõ không dấu cũng được)"
          type="search"
          value={query}
        />
        {query && (
          <button className={secondaryButton} onClick={() => setQuery("")} type="button">
            Xóa tìm kiếm
          </button>
        )}
      </div>
      {/* Kept mounted so screen readers announce each new result count. */}
      <p aria-live="polite" className={needle ? "mt-5 font-semibold" : "sr-only"}>
        {!needle
          ? ""
          : results.length
            ? `Tìm thấy ${results.length} khái niệm`
            : `Không tìm thấy khái niệm nào khớp “${query.trim()}”. Hãy thử từ ngắn hơn.`}
      </p>
      {needle ? (
        <ul aria-label="Kết quả tìm kiếm" className="mt-3 grid gap-2">
          {results.map(({ concept, place }) => (
            <li className="border-line min-w-0 rounded-lg border p-3" key={concept.id}>
              <PublishedConcept concept={concept} place={place} />
            </li>
          ))}
        </ul>
      ) : !tree.chapters.length ? (
        <p className="text-muted mt-5">Môn này chưa có chương nào.</p>
      ) : (
        <>
          <div className="mt-5 flex flex-wrap gap-2">
            <button
              className={secondaryButton}
              onClick={() => setExpanded(new Set(tree.chapters.map((chapter) => chapter.id)))}
              type="button"
            >
              Mở tất cả
            </button>
            <button
              className={secondaryButton}
              onClick={() => setExpanded(new Set())}
              type="button"
            >
              Thu gọn tất cả
            </button>
          </div>
          <ol aria-label={`Các chương của môn ${tree.subject.name}`} className="mt-4 grid gap-3">
            {tree.chapters.map((chapter, c) => {
              const open = expanded.has(chapter.id);
              const panelId = `platform-chapter-${chapter.id}`;
              const count = chapter.lessons.reduce(
                (sum, lesson) => sum + lesson.concepts.length,
                0,
              );
              return (
                <li className="border-line rounded-xl border" key={chapter.id}>
                  <h3>
                    <button
                      aria-controls={panelId}
                      aria-expanded={open}
                      className="hover:bg-app flex min-h-11 w-full items-start gap-3 rounded-xl p-4 text-left"
                      onClick={() => toggle(chapter.id)}
                      type="button"
                    >
                      <span aria-hidden="true" className="text-brand w-4 text-xl leading-6">
                        {open ? "−" : "+"}
                      </span>
                      <span className="wrap-anywhere min-w-0 flex-1">
                        <span className="text-muted block text-sm font-bold">Chương {c + 1}</span>
                        <span className="block text-lg font-bold">{chapter.name}</span>
                        <span className="text-muted block text-sm font-normal">
                          {chapter.lessons.length} bài học · {count} khái niệm
                        </span>
                      </span>
                    </button>
                  </h3>
                  <div className="border-line border-t px-4 pb-4" hidden={!open} id={panelId}>
                    <ol className="grid gap-4 pt-4">
                      {chapter.lessons.map((lesson, l) => (
                        <li key={lesson.id}>
                          <p className="wrap-anywhere font-semibold">
                            <span className="text-muted">Bài {l + 1}. </span>
                            {lesson.name}
                          </p>
                          {lesson.concepts.length ? (
                            <ul className="mt-2 grid gap-2">
                              {lesson.concepts.map((concept) => (
                                <li
                                  className={`border-line min-w-0 rounded-lg border p-3 ${concept.id === initialConceptId ? "border-brand bg-brand-soft/40" : ""}`}
                                  key={concept.id}
                                >
                                  <PublishedConcept
                                    concept={concept}
                                    initiallyOpen={concept.id === initialConceptId}
                                  />
                                </li>
                              ))}
                            </ul>
                          ) : (
                            <p className="text-muted mt-1 text-sm">Bài này chưa có khái niệm.</p>
                          )}
                        </li>
                      ))}
                    </ol>
                  </div>
                </li>
              );
            })}
          </ol>
        </>
      )}
    </section>
  );
}

function PublishedConcept({
  concept,
  place,
  initiallyOpen = false,
}: {
  concept: PlatformConcept;
  place?: string;
  initiallyOpen?: boolean;
}) {
  const [open, setOpen] = useState(initiallyOpen);
  const panelId = useId();
  const containerRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!initiallyOpen) return;
    const button = containerRef.current?.querySelector<HTMLButtonElement>("[data-concept-id]");
    button?.focus();
    containerRef.current?.scrollIntoView?.({ block: "nearest" });
  }, [initiallyOpen]);
  return (
    <div ref={containerRef}>
      <div className="flex min-w-0 flex-wrap items-start justify-between gap-2">
        <div className="wrap-anywhere min-w-0 grow basis-40">
          <p className="font-semibold">{concept.name}</p>
          {place && <p className="text-muted text-sm">{place}</p>}
          {concept.description && <p className="text-muted text-sm">{concept.description}</p>}
        </div>
        <Button
          aria-controls={panelId}
          aria-expanded={open}
          aria-label={`Tiên quyết của ${concept.name}`}
          autoFocus={initiallyOpen}
          className={`${secondaryButton} active:bg-brand-soft inline-flex cursor-pointer items-center gap-2 text-sm`}
          data-concept-id={concept.id}
          onClick={() => setOpen(!open)}
          type="button"
        >
          <span aria-hidden="true">{open ? "−" : "+"}</span>
          Tiên quyết
        </Button>
      </div>
      <div hidden={!open} id={panelId}>
        {open && (
          <div className="bg-brand-soft wrap-anywhere mt-3 grid min-w-0 gap-3 rounded-lg p-3 md:grid-cols-2">
            <PublishedLinks
              empty="Không có khái niệm cần học trước."
              icon="↳"
              items={concept.prerequisites ?? []}
              title="Cần học trước"
            />
            <PublishedLinks
              empty="Không có khái niệm được mở khóa."
              icon="↗"
              items={concept.dependents ?? []}
              title="Mở khóa"
            />
          </div>
        )}
      </div>
    </div>
  );
}

function PublishedLinks({
  title,
  icon,
  items,
  empty,
}: {
  title: string;
  icon: string;
  items: PlatformConceptLink[];
  empty: string;
}) {
  return (
    <section aria-label={title} className="min-w-0">
      <p className="flex items-center gap-2 text-sm font-semibold">
        <span aria-hidden="true" className="text-brand">
          {icon}
        </span>
        {title}
      </p>
      {items.length ? (
        <ul className="mt-1 grid list-disc gap-1 pl-5 text-sm">
          {items.map((item) => (
            <li key={item.id}>{item.name}</li>
          ))}
        </ul>
      ) : (
        <p className="text-muted mt-1 text-sm">{empty}</p>
      )}
    </section>
  );
}

function Problem({ problem, onRetry }: { problem: PlatformProblem; onRetry: () => void }) {
  return (
    <div className="bg-danger-soft text-danger mt-6 rounded-md p-4" role="alert">
      <p>{problem.message}</p>
      {problem.canRetry && (
        <button className={`${secondaryButton} mt-3`} onClick={onRetry} type="button">
          Thử lại
        </button>
      )}
    </div>
  );
}

function subjectDetails(subject: PlatformSubject) {
  return [subject.gradeLevel, subject.framework].filter(Boolean).join(" · ");
}

const primaryButton =
  "bg-brand min-h-11 rounded-md px-5 font-semibold text-white enabled:hover:brightness-95";
const secondaryButton =
  "border-line bg-paper text-brand hover:border-brand hover:bg-brand-soft min-h-11 rounded-md border px-4 font-semibold";
