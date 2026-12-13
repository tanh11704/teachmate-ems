import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Dialog } from "@teachmate/ui";
import { useIsPresent } from "framer-motion";
import type { Concept, ConceptLink, SubjectStatus } from "./api";
import { useConceptPrerequisites } from "./useConceptPrerequisites";
import { usePlatformCandidates } from "./usePlatformCandidates";
import {
  formatSubjectLabel,
  useSubjectCandidates,
  type SubjectLesson,
} from "./useSubjectCandidates";

export type PrerequisiteTarget = {
  id: string;
  name: string;
  subjectId: string;
  status?: Concept["status"];
  subjectStatus?: SubjectStatus;
};

type PickerMode = "SAME_SUBJECT" | "OTHER_SUBJECT" | "PLATFORM";

export function ConceptPrerequisites({
  session,
  tenantId,
  target,
  lessons,
  lessonsSubjectId,
  canAuthor,
  onNavigate,
  onOpenPlatform,
  onClose,
}: {
  session: LoginSession;
  tenantId: string;
  target: PrerequisiteTarget;
  lessons: SubjectLesson[];
  lessonsSubjectId?: string;
  canAuthor: boolean;
  onNavigate: (target: ConceptLink) => void;
  onOpenPlatform?: (target: ConceptLink) => void;
  onClose: () => void;
}) {
  const present = useIsPresent();
  const state = useConceptPrerequisites(session, tenantId, target.id, present);
  const [mode, setMode] = useState<PickerMode>("SAME_SUBJECT");
  const [selectedSubjectId, setSelectedSubjectId] = useState("");
  const [selectedPlatformSubjectId, setSelectedPlatformSubjectId] = useState("");
  const [selected, setSelected] = useState("");
  const [notice, setNotice] = useState("");

  const localConcepts = lessons.flatMap((lesson) => lesson.concepts);
  const resolvedLessonsSubjectId =
    lessonsSubjectId ?? localConcepts[0]?.subjectId ?? target.subjectId;
  const targetActive = target.status
    ? target.status === "ACTIVE"
    : localConcepts.find((c) => c.id === target.id)?.status === "ACTIVE";
  const targetSubjectActive = target.subjectStatus ? target.subjectStatus === "ACTIVE" : true;
  const canEdit = canAuthor && targetSubjectActive;
  const canAdd = canEdit && targetActive;

  const needsTargetTree =
    canAdd && mode === "SAME_SUBJECT" && target.subjectId !== resolvedLessonsSubjectId;
  const treeSubjectId = !canAdd
    ? null
    : mode === "OTHER_SUBJECT"
      ? selectedSubjectId || null
      : needsTargetTree
        ? target.subjectId
        : null;

  const candidatesState = useSubjectCandidates(
    session,
    tenantId,
    target.subjectId,
    present && canAdd && mode === "OTHER_SUBJECT",
    present ? treeSubjectId : null,
  );
  const platformCandidatesState = usePlatformCandidates(
    session,
    tenantId,
    present && canAdd && mode === "PLATFORM",
    present && canAdd && mode === "PLATFORM" ? selectedPlatformSubjectId || null : null,
  );

  const activeTreeState = mode === "PLATFORM" ? platformCandidatesState : candidatesState;
  const activeLessons: {
    id: string;
    name: string;
    concepts: { id: string; name: string; lessonId: string; status: Concept["status"] }[];
  }[] =
    mode === "PLATFORM"
      ? platformCandidatesState.lessons
      : treeSubjectId
        ? candidatesState.lessons
        : lessons;
  const candidates = activeLessons
    .flatMap((lesson) => lesson.concepts)
    .filter(
      (c) =>
        c.id !== target.id &&
        c.status === "ACTIVE" &&
        !state.data?.prerequisites.some((p) => p.id === c.id),
    );
  const disabled = !present || state.busy || state.loading;
  const showConceptPicker =
    mode === "SAME_SUBJECT" ||
    (mode === "OTHER_SUBJECT" &&
      Boolean(
        selectedSubjectId &&
        !candidatesState.loadingSubjects &&
        !candidatesState.subjectsError &&
        candidatesState.subjects.length > 0,
      )) ||
    (mode === "PLATFORM" &&
      Boolean(
        selectedPlatformSubjectId &&
        !platformCandidatesState.loadingSubjects &&
        !platformCandidatesState.subjectsError &&
        platformCandidatesState.subjects.length > 0,
      ));

  function selectMode(nextMode: PickerMode) {
    setMode(nextMode);
    setSelectedSubjectId("");
    setSelectedPlatformSubjectId("");
    setSelected("");
  }

  function renderSubjectPicker(options: {
    selectId: string;
    label: string;
    emptyMessage: string;
    selectedId: string;
    onSelect: (value: string) => void;
    subjects: { id: string; name: string; gradeLevel: string }[];
    loadingSubjects: boolean;
    subjectsError: string;
    canRetrySubjects: boolean;
    retrySubjects: () => void;
  }) {
    return (
      <div className="mt-3 min-w-0">
        {options.loadingSubjects && (
          <p className="text-muted text-sm" role="status">
            Đang tải môn học…
          </p>
        )}
        {options.subjectsError && (
          <div role="alert" className="bg-danger-soft text-danger rounded-md p-3 text-sm">
            <p>{options.subjectsError}</p>
            {options.canRetrySubjects && (
              <button
                type="button"
                className={`${button} mt-2`}
                disabled={!present || state.busy}
                onClick={options.retrySubjects}
              >
                Thử lại
              </button>
            )}
          </div>
        )}
        {!options.loadingSubjects && !options.subjectsError && !options.subjects.length && (
          <p className="text-muted text-sm">{options.emptyMessage}</p>
        )}
        {!options.loadingSubjects && !options.subjectsError && options.subjects.length > 0 && (
          <div className="min-w-0">
            <label className="block text-sm font-semibold" htmlFor={options.selectId}>
              {options.label}
            </label>
            <select
              id={options.selectId}
              className={selectClass}
              value={options.selectedId}
              disabled={disabled}
              onChange={(event) => {
                options.onSelect(event.target.value);
                setSelected("");
              }}
            >
              <option value="">Chọn môn học…</option>
              {options.subjects.map((subject) => (
                <option key={subject.id} value={subject.id}>
                  {formatSubjectLabel(subject.name, subject.gradeLevel)}
                </option>
              ))}
            </select>
          </div>
        )}
      </div>
    );
  }

  function links(title: string, items: ConceptLink[], removable: boolean) {
    return (
      <section className="mt-4" aria-label={title}>
        <h3 className="font-semibold">{title}</h3>
        {!items.length ? (
          <p className="text-muted mt-1 text-sm">Chưa có quan hệ.</p>
        ) : (
          <ul className="divide-line mt-1 divide-y">
            {items.map((item) => {
              const isPlatform = item.source === "PLATFORM";
              const isPlatformArchived = isPlatform && item.status === "ARCHIVED";
              return (
                <li
                  key={item.id}
                  className="flex flex-wrap items-center justify-between gap-2 py-2.5"
                >
                  <div className="min-w-0 flex-1 basis-48">
                    {isPlatformArchived ? (
                      <span className="font-medium">{item.name}</span>
                    ) : (
                      <button
                        type="button"
                        className="text-brand action-link focus-visible:outline-brand cursor-pointer text-left font-medium underline focus-visible:outline-2 focus-visible:outline-offset-2 disabled:cursor-not-allowed disabled:opacity-50"
                        disabled={disabled}
                        onClick={() => (isPlatform ? onOpenPlatform?.(item) : onNavigate(item))}
                      >
                        {item.name}
                      </button>
                    )}
                    <div className="mt-1 flex flex-wrap items-center gap-1.5 text-xs">
                      <span className="text-muted text-sm">{item.lessonName}</span>
                      {isPlatform ? (
                        <>
                          <span className="bg-brand-soft text-brand rounded-full px-2 py-0.5 font-medium">
                            Chương trình chuẩn
                          </span>
                          {item.subjectName && (
                            <span className="text-muted text-sm">
                              {formatSubjectLabel(item.subjectName, item.subjectGradeLevel ?? "")}
                            </span>
                          )}
                        </>
                      ) : (
                        item.subjectId &&
                        item.subjectId !== target.subjectId &&
                        item.subjectName && (
                          <span className="border-line bg-app text-ink rounded-full border px-2 py-0.5 font-medium">
                            Môn khác:{" "}
                            {formatSubjectLabel(item.subjectName, item.subjectGradeLevel ?? "")}
                          </span>
                        )
                      )}
                      {!isPlatform && item.subjectStatus === "ARCHIVED" && (
                        <span className="bg-danger-soft text-danger rounded-full px-2 py-0.5 font-medium">
                          đã lưu trữ
                        </span>
                      )}
                      {item.status === "ARCHIVED" && (
                        <span className="bg-app text-muted rounded-full px-2 py-0.5 font-medium">
                          {isPlatform ? "đã ẩn ở chương trình chuẩn" : "đã ẩn"}
                        </span>
                      )}
                    </div>
                  </div>
                  {removable && canEdit && (
                    <button
                      type="button"
                      disabled={disabled}
                      className={`${button} shrink-0`}
                      aria-label={`Xóa tiên quyết ${item.name}`}
                      onClick={() => {
                        setNotice("");
                        void state.remove(item.id).then((saved) => {
                          if (saved) setNotice("Đã xóa tiên quyết.");
                        });
                      }}
                    >
                      Xóa
                    </button>
                  )}
                </li>
              );
            })}
          </ul>
        )}
      </section>
    );
  }

  return (
    <Dialog title={`Tiên quyết: ${target.name}`} panel onClose={onClose} busy={state.busy}>
      {notice && (
        <p
          role="status"
          className="border-success/30 text-success mb-3 rounded-md border p-3 text-sm"
        >
          {notice}
        </p>
      )}
      {!notice && <p role="status" />}
      {state.loading && <p role="status">Đang tải tiên quyết…</p>}
      {state.error && (
        <div role="alert" className="bg-danger-soft text-danger mt-2 rounded-md p-3 text-sm">
          <p>{state.error}</p>
          {state.canRetry && (
            <button
              type="button"
              className={`${button} mt-2`}
              disabled={!present || state.busy}
              onClick={state.retry}
            >
              Thử lại
            </button>
          )}
        </div>
      )}
      {state.data && (
        <>
          {links("Cần học trước", state.data.prerequisites, true)}
          {links("Mở khóa", state.data.dependents, false)}
          {canAuthor && !targetSubjectActive && (
            <p className="bg-app text-muted mt-4 rounded-md p-3 text-sm">
              Môn học này đã lưu trữ nên chỉ xem được, không thể thêm hoặc xóa tiên quyết.
            </p>
          )}
          {canAdd && (
            <form
              className="border-line mt-5 border-t pt-4"
              onSubmit={(event) => {
                event.preventDefault();
                if (selected && candidates.some((c) => c.id === selected)) {
                  setNotice("");
                  void state
                    .add(selected, mode === "PLATFORM" ? "PLATFORM" : undefined)
                    .then((saved) => {
                      if (saved) {
                        setSelected("");
                        setNotice("Đã thêm tiên quyết.");
                      }
                    });
                }
              }}
            >
              <fieldset className="min-w-0">
                <legend className="text-sm font-semibold">Nguồn kiến thức</legend>
                <div className="mt-2 flex flex-col gap-2 sm:flex-row sm:flex-wrap">
                  <label className={radioOption}>
                    <input
                      type="radio"
                      name="prerequisite-source"
                      value="SAME_SUBJECT"
                      checked={mode === "SAME_SUBJECT"}
                      disabled={disabled}
                      onChange={() => selectMode("SAME_SUBJECT")}
                    />
                    <span>Cùng môn</span>
                  </label>
                  <label className={radioOption}>
                    <input
                      type="radio"
                      name="prerequisite-source"
                      value="OTHER_SUBJECT"
                      checked={mode === "OTHER_SUBJECT"}
                      disabled={disabled}
                      onChange={() => selectMode("OTHER_SUBJECT")}
                    />
                    <span>Tìm ở môn khác</span>
                  </label>
                  <label className={radioOption}>
                    <input
                      type="radio"
                      name="prerequisite-source"
                      value="PLATFORM"
                      checked={mode === "PLATFORM"}
                      disabled={disabled}
                      onChange={() => selectMode("PLATFORM")}
                    />
                    <span>Chương trình chuẩn</span>
                  </label>
                </div>
              </fieldset>

              {mode === "OTHER_SUBJECT" &&
                renderSubjectPicker({
                  selectId: "prerequisite-subject",
                  label: "Chọn môn học",
                  emptyMessage: "Không có môn học khác đang hoạt động.",
                  selectedId: selectedSubjectId,
                  onSelect: setSelectedSubjectId,
                  subjects: candidatesState.subjects,
                  loadingSubjects: candidatesState.loadingSubjects,
                  subjectsError: candidatesState.subjectsError,
                  canRetrySubjects: candidatesState.canRetrySubjects,
                  retrySubjects: candidatesState.retrySubjects,
                })}

              {mode === "PLATFORM" &&
                renderSubjectPicker({
                  selectId: "prerequisite-platform-subject",
                  label: "Chọn môn chương trình chuẩn",
                  emptyMessage: "Chương trình chuẩn chưa có môn học nào được phát hành.",
                  selectedId: selectedPlatformSubjectId,
                  onSelect: setSelectedPlatformSubjectId,
                  subjects: platformCandidatesState.subjects,
                  loadingSubjects: platformCandidatesState.loadingSubjects,
                  subjectsError: platformCandidatesState.subjectsError,
                  canRetrySubjects: platformCandidatesState.canRetrySubjects,
                  retrySubjects: platformCandidatesState.retrySubjects,
                })}

              {showConceptPicker && (
                <div className="mt-3 min-w-0">
                  {activeTreeState.loadingLessons && (
                    <p className="text-muted text-sm" role="status">
                      Đang tải kiến thức…
                    </p>
                  )}
                  {activeTreeState.lessonsError && (
                    <div role="alert" className="bg-danger-soft text-danger rounded-md p-3 text-sm">
                      <p>{activeTreeState.lessonsError}</p>
                      {activeTreeState.canRetryLessons && (
                        <button
                          type="button"
                          className={`${button} mt-2`}
                          disabled={!present || state.busy}
                          onClick={activeTreeState.retryLessons}
                        >
                          Thử lại
                        </button>
                      )}
                    </div>
                  )}
                  {!activeTreeState.loadingLessons && !activeTreeState.lessonsError && (
                    <>
                      <label className="block text-sm font-semibold" htmlFor="prerequisite-picker">
                        Chọn kiến thức cần học trước
                      </label>
                      <select
                        id="prerequisite-picker"
                        className={selectClass}
                        value={selected}
                        disabled={disabled || !candidates.length}
                        onChange={(event) => setSelected(event.target.value)}
                      >
                        <option value="">Chọn kiến thức…</option>
                        {activeLessons
                          .filter((lesson) => candidates.some((c) => c.lessonId === lesson.id))
                          .map((lesson) => (
                            <optgroup key={lesson.id} label={lesson.name}>
                              {candidates
                                .filter((c) => c.lessonId === lesson.id)
                                .map((c) => (
                                  <option key={c.id} value={c.id}>
                                    {c.name}
                                  </option>
                                ))}
                            </optgroup>
                          ))}
                      </select>
                      {!candidates.length && (
                        <p className="text-muted mt-2 text-sm">
                          {mode === "OTHER_SUBJECT" || mode === "PLATFORM"
                            ? "Môn này chưa có kiến thức có thể chọn."
                            : "Không còn kiến thức có thể chọn trong môn này."}
                        </p>
                      )}
                    </>
                  )}
                </div>
              )}

              {mode === "PLATFORM" && (
                <p className="text-muted mt-2 text-sm">
                  Kiến thức chuẩn chỉ xem được; bạn không sửa được nội dung của chúng.
                </p>
              )}

              <button
                type="submit"
                className="bg-brand mt-3 min-h-11 cursor-pointer rounded-md px-4 py-2 font-semibold text-white enabled:hover:brightness-95 disabled:cursor-not-allowed disabled:opacity-50"
                disabled={disabled || !selected || !candidates.some((c) => c.id === selected)}
              >
                {state.busy ? "Đang lưu…" : "Thêm tiên quyết"}
              </button>
            </form>
          )}
        </>
      )}
    </Dialog>
  );
}

const button =
  "border-line bg-paper min-h-11 cursor-pointer rounded-md border px-3 py-2 text-sm font-semibold enabled:hover:border-brand enabled:hover:bg-brand-soft disabled:cursor-not-allowed disabled:opacity-50";
const selectClass =
  "border-line bg-paper focus:border-brand mt-1.5 min-h-11 w-full min-w-0 rounded-md border p-2";
const radioOption =
  "border-line bg-paper has-[:checked]:border-brand has-[:checked]:bg-brand-soft flex min-h-11 cursor-pointer items-center gap-2 rounded-md border px-3 py-2 text-sm font-medium";
