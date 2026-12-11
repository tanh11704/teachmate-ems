import type { LoginSession } from "@teachmate/auth";
import { Button, ConfirmDialog } from "@teachmate/ui";
import { useEffect, useId, useRef, useState } from "react";
import type {
  CandidateConceptQueueItem,
  ConceptSuggestion,
  ConceptSuggestionConfirmation,
  ExtractedQuestion,
} from "./api";
import { ConceptPicker, type SelectedConcept } from "./ConceptPicker";
import { AlertIcon, CheckIcon, LockIcon, SparklesIcon } from "./icons";
import { confidenceClass } from "./importProgress";
import { fieldInput, primaryButton, secondaryButton } from "./importReviewStyles";
import { QuestionContent } from "./QuestionContent";
import { useConceptOptions, type ConceptSource } from "./useConceptOptions";
import type { useConceptSuggestions } from "./useConceptSuggestions";

type QueueState = ReturnType<typeof useConceptSuggestions>;
type QueueProps = {
  session: LoginSession;
  workspaceId: string;
  candidates: ExtractedQuestion[];
  state: QueueState;
  disabled: boolean;
};
const maxBulk = 100;
export const missingConceptLabel = "Khái niệm không còn tồn tại";
const percent = new Intl.NumberFormat("vi-VN", { style: "percent", maximumFractionDigits: 1 });
const reviewTime = new Intl.DateTimeFormat("vi-VN", {
  hour: "2-digit",
  minute: "2-digit",
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
  timeZone: "Asia/Ho_Chi_Minh",
});
const resultLabels: Record<ConceptSuggestionConfirmation["result"], string> = {
  CONFIRMED: "Đã lưu",
  SKIPPED_LOW_CONFIDENCE: "Độ tin cậy thấp – duyệt từng câu",
  SKIPPED_LOCKED: "Giáo viên đã khóa",
  SKIPPED_NOT_PENDING: "Câu không còn chờ duyệt",
  SKIPPED_UNAVAILABLE: "Khái niệm không còn dùng được",
  NOT_FOUND: "Không tìm thấy gợi ý",
};
const sources: Record<ConceptSource, string> = {
  PLATFORM: "Chương trình chuẩn",
  WORKSPACE: "Chương trình của tôi",
};
const rowClass = "border-line bg-paper min-w-0 rounded-xl border p-3";
const badgeClass =
  "inline-flex max-w-full items-center gap-1 rounded-full px-2.5 py-1 text-xs font-semibold";

function nameOf(suggestion: ConceptSuggestion) {
  return suggestion.label?.name ?? missingConceptLabel;
}

export function ConceptSuggestionQueue(props: QueueProps) {
  const title = useId();
  const { state } = props;
  const errorPanel = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (state.error) errorPanel.current?.scrollIntoView?.({ block: "nearest" });
  }, [state.error]);
  return (
    <section
      aria-labelledby={title}
      className="border-line bg-paper mt-5 min-w-0 space-y-4 rounded-xl border p-3 sm:p-4"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 id={title} className="flex items-center gap-2 text-base font-bold">
          <SparklesIcon className="text-brand size-5 shrink-0" />
          Gợi ý khái niệm tự động
        </h3>
        {state.queue && state.error?.canRetry !== false && (
          <span className={`${badgeClass} bg-app text-muted break-all`}>
            Mô hình {state.queue.modelVersion}
          </span>
        )}
      </div>
      {state.error && (
        <div
          ref={errorPanel}
          role="alert"
          className="bg-danger-soft text-danger grid grid-cols-[auto_minmax(0,1fr)] items-center gap-2 rounded-lg p-3 text-sm sm:grid-cols-[auto_minmax(0,1fr)_auto]"
        >
          <AlertIcon className="size-4 shrink-0" />
          <p className="min-w-0">{state.error.message}</p>
          {state.error.canRetry && (
            <Button
              className={`${secondaryButton} col-start-2 justify-self-start sm:col-start-3`}
              type="button"
              disabled={props.disabled || state.loading}
              onClick={() => void state.reload()}
            >
              Thử lại
            </Button>
          )}
        </div>
      )}
      {state.loading && (
        <p className="text-muted flex items-center gap-2 text-sm" role="status">
          <span
            aria-hidden="true"
            className="border-line border-t-brand size-4 rounded-full border-2 motion-safe:animate-spin"
          />
          Đang tải gợi ý…
        </p>
      )}
      {state.queue && state.error?.canRetry !== false && (
        <QueueContent {...props} queue={state.queue} />
      )}
    </section>
  );
}

function QueueContent({
  session,
  workspaceId,
  candidates,
  state,
  disabled,
  queue,
}: QueueProps & { queue: NonNullable<QueueState["queue"]> }) {
  const [selected, setSelected] = useState<string[]>([]);
  const [editIndex, setEditIndex] = useState<number | null>(null);
  const [reviewedIndex, setReviewedIndex] = useState<number | null>(null);
  const [feedback, setFeedback] = useState("");
  const [resultNames, setResultNames] = useState<Record<string, string>>({});
  const editorTrigger = useRef<HTMLButtonElement>(null);
  const reviewedRow = useRef<HTMLLIElement>(null);
  const feedbackStatus = useRef<HTMLParagraphElement>(null);
  const resultHeading = useRef<HTMLHeadingElement>(null);
  useEffect(() => {
    if (state.results.length) resultHeading.current?.focus();
  }, [state.results]);
  useEffect(() => {
    if (reviewedIndex !== null) {
      const action = reviewedRow.current?.querySelector("button") ?? feedbackStatus.current;
      action?.focus();
    }
  }, [reviewedIndex]);
  const busy = disabled || Boolean(state.pending) || state.loading;
  const pending = queue.items.filter(
    (item) =>
      item.candidateStatus === "PENDING" && candidates[item.candidateIndex]?.status === "PENDING",
  );
  const unlocked = pending.filter((item) => !item.locked);
  const locked = queue.items.filter((item) => item.locked);
  const high = unlocked.flatMap((item) =>
    item.open.filter((row) => row.highConfidence).map((row) => ({ item, row })),
  );
  const low = unlocked.filter((item) => item.open.some((row) => !row.highConfidence));
  const available = high.filter(({ row }) => row.label?.selectable);
  const availableIds = new Set(available.map(({ row }) => row.suggestionId));
  const chosen = selected.filter((id) => availableIds.has(id));

  async function confirm() {
    if (!chosen.length) return;
    const names = Object.fromEntries(
      available
        .filter(({ row }) => chosen.includes(row.suggestionId))
        .map(({ row }) => [row.suggestionId, nameOf(row)]),
    );
    setFeedback("");
    if (await state.confirm(chosen)) {
      setResultNames(names);
      setSelected([]);
    }
  }

  function editor(item: CandidateConceptQueueItem) {
    if (editIndex !== item.candidateIndex || !pending.includes(item)) return null;
    return (
      <CandidateEditor
        key={item.candidateIndex}
        item={item}
        session={session}
        workspaceId={workspaceId}
        busy={busy}
        saving={state.pending === `review:${item.candidateIndex}`}
        onClose={() => {
          setEditIndex(null);
          editorTrigger.current?.focus();
        }}
        onSave={async (ids, primary) => {
          setFeedback("");
          if (await state.review(item.candidateIndex, ids, primary)) {
            setEditIndex(null);
            setReviewedIndex(item.candidateIndex);
            setFeedback(`Đã lưu khái niệm cho câu ${item.candidateIndex + 1}.`);
          }
        }}
      />
    );
  }

  function openEditor(index: number, trigger: HTMLButtonElement) {
    editorTrigger.current = trigger;
    setReviewedIndex(null);
    setEditIndex(index);
  }

  return (
    <>
      <p className="text-muted text-sm">
        Chỉ những khái niệm bạn xác nhận mới được lưu. Gợi ý độ tin cậy thấp cần duyệt từng câu.
      </p>
      {unlocked.length > 0 && (
        <GenerationForm
          session={session}
          workspaceId={workspaceId}
          busy={busy}
          generating={state.pending === "generate"}
          replacesOpen={unlocked.some((item) => item.open.length > 0)}
          onGenerate={async (subject, source) => {
            setFeedback("");
            if (await state.generate(subject, source)) {
              setSelected([]);
              setEditIndex(null);
              setFeedback("Đã cập nhật gợi ý.");
            }
          }}
        />
      )}
      {feedback && (
        <p
          ref={feedbackStatus}
          role="status"
          tabIndex={-1}
          className="text-success scroll-mt-20 text-sm font-medium"
        >
          {feedback}
        </p>
      )}
      <ul aria-label="Tóm tắt gợi ý" className="flex flex-wrap gap-2">
        <li className={`${badgeClass} bg-brand-soft text-brand`}>Độ tin cậy cao: {high.length}</li>
        <li className={`${badgeClass} bg-attention/20 text-ink`}>
          Cần duyệt từng câu: {low.length}
        </li>
        <li className={`${badgeClass} bg-success/10 text-success`}>Đã khóa: {locked.length}</li>
      </ul>
      {chosen.length > 0 && (
        <div
          aria-label="Xác nhận gợi ý đã chọn"
          className="border-line bg-paper sticky top-16 z-20 flex flex-wrap items-center gap-2 rounded-xl border p-3 shadow-sm"
        >
          <Button
            className={`${primaryButton} min-h-10 flex-1 whitespace-nowrap text-sm sm:flex-none`}
            type="button"
            disabled={busy}
            onClick={() => void confirm()}
          >
            {state.pending === "confirm" ? "Đang xác nhận…" : `Xác nhận ${chosen.length} gợi ý`}
          </Button>
          <Button
            className={`${secondaryButton} min-h-10 whitespace-nowrap text-sm`}
            type="button"
            disabled={busy}
            onClick={() => setSelected([])}
          >
            Bỏ chọn
          </Button>
        </div>
      )}
      {state.results.length > 0 && (
        <div className="border-line min-w-0 space-y-2 rounded-xl border p-3" aria-live="polite">
          <h4 ref={resultHeading} tabIndex={-1} className="scroll-mt-20 font-semibold">
            Kết quả xác nhận
          </h4>
          <ul className="space-y-1.5 text-sm">
            {state.results.map(({ suggestionId, candidateIndex, result }) => (
              <li
                key={suggestionId}
                className="flex min-w-0 flex-wrap items-center justify-between gap-2"
              >
                <span className="min-w-0 [overflow-wrap:anywhere]">
                  {candidateIndex !== null && `Câu ${candidateIndex + 1}`}
                  {resultNames[suggestionId] &&
                    `${candidateIndex !== null ? " · " : ""}${resultNames[suggestionId]}`}
                </span>
                <span
                  className={`${badgeClass} ${result === "CONFIRMED" ? "bg-success/10 text-success" : "bg-attention/20 text-ink"}`}
                >
                  {result === "CONFIRMED" ? (
                    <CheckIcon className="size-4 shrink-0" />
                  ) : (
                    <AlertIcon className="size-4 shrink-0" />
                  )}
                  {resultLabels[result]}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
      {high.length > 0 && (
        <div className="space-y-2.5">
          <div className="flex flex-wrap items-start justify-between gap-2">
            <h4 className="font-bold">
              Độ tin cậy cao{" "}
              <span className="text-muted text-sm font-normal">
                ≥ {percent.format(queue.highConfidenceThreshold)}
              </span>
            </h4>
            <Button
              className={`${secondaryButton} text-sm`}
              type="button"
              disabled={
                busy ||
                availableIds.size === 0 ||
                available.slice(0, maxBulk).every(({ row }) => chosen.includes(row.suggestionId))
              }
              onClick={() =>
                setSelected(available.slice(0, maxBulk).map(({ row }) => row.suggestionId))
              }
            >
              Chọn tất cả độ tin cậy cao
            </Button>
          </div>
          {available.length > maxBulk && (
            <p className="text-muted text-sm">Chọn tối đa {maxBulk} gợi ý mỗi lượt.</p>
          )}
          <ul className="space-y-2">
            {unlocked.map((item) => {
              const rows = item.open.filter((row) => row.highConfidence);
              if (!rows.length) return null;
              const highOnly = rows.length === item.open.length;
              return (
                <li className="min-w-0 space-y-2" key={item.candidateIndex}>
                  <ul className="space-y-2">
                    {rows.map((row) => (
                      <li
                        className={`${rowClass} flex flex-wrap items-start gap-3 md:flex-nowrap`}
                        key={row.suggestionId}
                      >
                        <input
                          type="checkbox"
                          className="accent-brand focus-visible:outline-brand mt-1 size-4 shrink-0 cursor-pointer focus-visible:outline-2 disabled:cursor-not-allowed"
                          checked={chosen.includes(row.suggestionId)}
                          aria-label={`Chọn gợi ý câu ${item.candidateIndex + 1}: ${nameOf(row)}`}
                          disabled={
                            busy ||
                            !row.label?.selectable ||
                            (chosen.length >= maxBulk && !chosen.includes(row.suggestionId))
                          }
                          onChange={(event) =>
                            setSelected(
                              event.target.checked
                                ? [...chosen, row.suggestionId]
                                : chosen.filter((id) => id !== row.suggestionId),
                            )
                          }
                        />
                        <div className="min-w-0 flex-1 basis-3/4 text-sm md:basis-auto">
                          <p className="font-semibold">Câu {item.candidateIndex + 1}</p>
                          <Excerpt
                            value={candidates[item.candidateIndex]?.content ?? ""}
                            session={session}
                            workspaceId={workspaceId}
                          />
                        </div>
                        <div className="w-full min-w-0 space-y-1 pl-7 text-sm md:max-w-[42%] md:pl-0">
                          <SuggestionDetail row={row} />
                          {highOnly && row === rows[0] && (
                            <Button
                              className={`${secondaryButton} mt-1 text-sm`}
                              type="button"
                              disabled={busy}
                              aria-label={`Duyệt khái niệm câu ${item.candidateIndex + 1}`}
                              onClick={(event) =>
                                openEditor(item.candidateIndex, event.currentTarget)
                              }
                            >
                              Duyệt câu này
                            </Button>
                          )}
                        </div>
                      </li>
                    ))}
                  </ul>
                  {highOnly && editor(item)}
                </li>
              );
            })}
          </ul>
        </div>
      )}
      {low.length > 0 && (
        <div className="space-y-2.5">
          <h4 className="font-bold">Cần duyệt từng câu</h4>
          <ul className="space-y-2">
            {low.map((item) => (
              <li
                className={`${editIndex === item.candidateIndex ? "min-w-0" : rowClass} space-y-3`}
                key={item.candidateIndex}
              >
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <p className="text-sm font-semibold">Câu {item.candidateIndex + 1}</p>
                  <Button
                    className={`${secondaryButton} text-sm`}
                    type="button"
                    disabled={busy}
                    onClick={(event) => openEditor(item.candidateIndex, event.currentTarget)}
                    aria-label={`Duyệt câu này: Câu ${item.candidateIndex + 1}`}
                  >
                    Duyệt câu này
                  </Button>
                </div>
                <ul className="flex flex-wrap gap-2">
                  {item.open
                    .filter((row) => !row.highConfidence)
                    .map((row) => (
                      <li
                        className={`${badgeClass} bg-app text-ink flex-wrap [overflow-wrap:anywhere]`}
                        key={row.suggestionId}
                      >
                        <span className="min-w-0">{nameOf(row)}</span>
                        <Confidence row={row} />
                      </li>
                    ))}
                </ul>
                {editor(item)}
              </li>
            ))}
          </ul>
        </div>
      )}
      {locked.length > 0 && (
        <div className="space-y-2.5">
          <h4 className="font-bold">Khái niệm đã xác nhận</h4>
          <ul className="space-y-2">
            {locked.map((item) => (
              <li
                ref={reviewedIndex === item.candidateIndex ? reviewedRow : undefined}
                className={`${editIndex === item.candidateIndex ? "min-w-0" : rowClass} space-y-3`}
                key={item.candidateIndex}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <p className="text-sm font-semibold">Câu {item.candidateIndex + 1}</p>
                    <span className={`${badgeClass} bg-success/10 text-success`}>
                      <LockIcon className="size-4 shrink-0" />
                      Đã xác nhận
                    </span>
                  </div>
                  {pending.includes(item) && (
                    <Button
                      className={`${secondaryButton} scroll-mt-20 text-sm`}
                      type="button"
                      disabled={busy}
                      onClick={(event) => openEditor(item.candidateIndex, event.currentTarget)}
                      aria-label={`Sửa khái niệm câu ${item.candidateIndex + 1}`}
                    >
                      Sửa
                    </Button>
                  )}
                </div>
                <ul className="space-y-2">
                  {item.confirmed.map((row) => (
                    <li
                      className="flex min-w-0 flex-wrap items-baseline gap-x-2 gap-y-1 text-sm"
                      key={row.suggestionId}
                    >
                      <span
                        className={`${badgeClass} bg-success/10 text-success [overflow-wrap:anywhere]`}
                      >
                        {nameOf(row)}
                        {row.primary && " · Chính"}
                      </span>
                      <p className="text-muted min-w-0 text-xs [overflow-wrap:anywhere]">
                        {provenance(row, session.user.id)}
                      </p>
                    </li>
                  ))}
                </ul>
                {editor(item)}
              </li>
            ))}
          </ul>
        </div>
      )}
      {!high.length && !low.length && !locked.length && (
        <p className="text-muted bg-app flex items-center gap-2 rounded-lg p-3 text-sm">
          <SparklesIcon className="size-4 shrink-0" />
          {unlocked.length ? "Chưa có gợi ý. Chọn môn rồi bấm Tạo gợi ý." : "Chưa có gợi ý."}
        </p>
      )}
    </>
  );
}

function Excerpt({
  value,
  session,
  workspaceId,
}: {
  value: string;
  session: LoginSession;
  workspaceId: string;
}) {
  return (
    <div className="text-muted line-clamp-2 min-w-0 [overflow-wrap:anywhere]">
      <QuestionContent value={value} session={session} workspaceId={workspaceId} excerpt />
    </div>
  );
}

function Confidence({ row }: { row: ConceptSuggestion }) {
  if (row.confidence === null) return null;
  return (
    <span
      className={`${confidenceClass(row.confidence)} rounded px-1.5 py-0.5 text-xs font-semibold`}
    >
      {percent.format(row.confidence)}
    </span>
  );
}

function SuggestionDetail({ row }: { row: ConceptSuggestion }) {
  return (
    <>
      <div className="flex flex-wrap items-start gap-2">
        <span className="min-w-0 font-semibold [overflow-wrap:anywhere]">{nameOf(row)}</span>
        <Confidence row={row} />
      </div>
      {row.label && (
        <p className="text-muted text-xs [overflow-wrap:anywhere]">
          {row.label.chapterName} › {row.label.lessonName}
        </p>
      )}
      {row.label?.selectable === false && (
        <p className="text-danger text-xs">Khái niệm không còn dùng được.</p>
      )}
    </>
  );
}

function provenance(row: ConceptSuggestion, accountId: string) {
  const source =
    row.origin === "AI"
      ? ["AI", row.confidence !== null && percent.format(row.confidence), row.modelVersion]
          .filter(Boolean)
          .join(" · ")
      : "Giáo viên chọn";
  const reviewedAt = row.reviewedAt ? new Date(row.reviewedAt) : null;
  return reviewedAt && !Number.isNaN(reviewedAt.getTime())
    ? `${source} · ${row.reviewedBy === accountId ? "Bạn duyệt" : "Đã duyệt"} ${reviewTime.format(reviewedAt)}`
    : source;
}

function GenerationForm({
  session,
  workspaceId,
  busy,
  generating,
  replacesOpen,
  onGenerate,
}: {
  session: LoginSession;
  workspaceId: string;
  busy: boolean;
  generating: boolean;
  replacesOpen: boolean;
  onGenerate: (subject: string, source: ConceptSource) => Promise<void>;
}) {
  const [source, setSource] = useState<ConceptSource>("PLATFORM");
  const [subject, setSubject] = useState("");
  const [showConfirm, setShowConfirm] = useState(false);
  const options = useConceptOptions(session, workspaceId, source, subject);
  const id = useId();
  async function generate() {
    if (!options.selectedSubjectId) return;
    setShowConfirm(false);
    await onGenerate(options.selectedSubjectId, source);
  }
  return (
    <div className="border-line bg-app space-y-2 rounded-xl border p-3">
      <div className="grid min-w-0 items-end gap-3 lg:grid-cols-[auto_minmax(0,1fr)_auto]">
        <div
          role="group"
          aria-label="Nguồn chương trình"
          className="flex min-w-0 flex-wrap gap-1.5"
        >
          {(["PLATFORM", "WORKSPACE"] as const).map((value) => (
            <Button
              className={`${secondaryButton} flex-1 px-2 text-xs lg:flex-none`}
              key={value}
              type="button"
              disabled={busy}
              aria-pressed={source === value}
              onClick={() => {
                setSource(value);
                setSubject("");
              }}
            >
              {sources[value]}
            </Button>
          ))}
        </div>
        <label htmlFor={id} className="block min-w-0 text-sm font-semibold">
          Môn tạo gợi ý
          <select
            id={id}
            className={`${fieldInput} bg-paper min-h-10 min-w-0 cursor-pointer disabled:cursor-not-allowed`}
            value={options.selectedSubjectId ?? ""}
            disabled={busy || options.subjects.length === 0}
            onChange={(event) => setSubject(event.target.value)}
          >
            {!options.subjects.length && (
              <option value="">{options.loading ? "Đang tải môn học…" : "Chưa có môn học"}</option>
            )}
            {options.subjects.map((option) => (
              <option key={option.id} value={option.id}>
                {option.name}
              </option>
            ))}
          </select>
        </label>
        <Button
          className={`${primaryButton} min-h-10 w-full text-sm`}
          type="button"
          disabled={busy || !options.selectedSubjectId}
          onClick={() => (replacesOpen ? setShowConfirm(true) : void generate())}
        >
          {generating ? "Đang tạo gợi ý…" : "Tạo gợi ý"}
        </Button>
      </div>
      {options.error && (
        <div className="text-danger flex flex-wrap items-center gap-2 text-sm" role="alert">
          {options.error.message}
          {options.error.canRetry && (
            <Button
              type="button"
              className={secondaryButton}
              disabled={busy}
              onClick={options.retry}
            >
              Thử tải môn học
            </Button>
          )}
        </div>
      )}
      {showConfirm && (
        <ConfirmDialog
          title="Tạo lại gợi ý?"
          description="Hệ thống sẽ thay các gợi ý đang mở. Các câu đã xác nhận sẽ giữ nguyên khái niệm."
          confirmLabel="Tạo lại gợi ý"
          onConfirm={() => void generate()}
          onCancel={() => setShowConfirm(false)}
        />
      )}
    </div>
  );
}

function CandidateEditor({
  item,
  session,
  workspaceId,
  busy,
  saving,
  onClose,
  onSave,
}: {
  item: CandidateConceptQueueItem;
  session: LoginSession;
  workspaceId: string;
  busy: boolean;
  saving: boolean;
  onClose: () => void;
  onSave: (ids: string[], primary: string | null) => Promise<void>;
}) {
  const start = item.locked ? item.confirmed : item.open.filter((row) => row.label?.selectable);
  const [concepts, setConcepts] = useState<SelectedConcept[]>(() =>
    start.map((row) => ({
      conceptId: row.conceptId,
      name: nameOf(row),
      subjectName: row.label?.subjectName ?? null,
      chapterName: row.label?.chapterName ?? null,
      lessonName: row.label?.lessonName ?? null,
      source: row.label ? (row.label.platform ? "PLATFORM" : "WORKSPACE") : null,
      selectable: row.label?.selectable ?? false,
    })),
  );
  const [primary, setPrimary] = useState(
    item.locked
      ? (start.find((row) => row.primary)?.conceptId ?? null)
      : (start[0]?.conceptId ?? null),
  );
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => {
    heading.current?.focus();
  }, []);
  const hasUnavailable = concepts.some((concept) => !concept.selectable);
  return (
    <fieldset disabled={busy} className="min-w-0 space-y-3">
      <h5 ref={heading} tabIndex={-1} className="scroll-mt-24 text-sm font-bold">
        Chọn khái niệm cho câu {item.candidateIndex + 1}
      </h5>
      <ConceptPicker
        session={session}
        tenantId={workspaceId}
        defaultSource={start[0]?.label?.platform ? "PLATFORM" : "WORKSPACE"}
        selected={concepts}
        primaryConceptId={primary}
        error={hasUnavailable ? "Gỡ khái niệm không còn dùng được trước khi lưu." : undefined}
        onChange={(picked, nextPrimary) => {
          setConcepts(picked);
          setPrimary(nextPrimary);
        }}
      />
      <div className="flex flex-wrap gap-2">
        <Button
          type="button"
          className={primaryButton}
          disabled={busy || !concepts.length || hasUnavailable}
          onClick={() =>
            void onSave(
              concepts.map((concept) => concept.conceptId),
              primary,
            )
          }
        >
          {saving ? "Đang lưu…" : "Lưu khái niệm"}
        </Button>
        <Button type="button" className={secondaryButton} disabled={busy} onClick={onClose}>
          Hủy sửa
        </Button>
      </div>
    </fieldset>
  );
}
