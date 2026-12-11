import { Button, ConfirmDialog } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { QuestionModal } from "./QuestionModal";
import { SubjectInput } from "./SubjectInput";
import {
  pageGroups,
  matchesFilter,
  confidenceClass,
  processingLabel,
  duplicateLabel,
  fieldProblem,
  shortFieldNames,
  unresolvedCounts,
  unresolvedReasons,
} from "./importProgress";
import { useCallback, useEffect, useState, type ComponentType, type ReactNode } from "react";
import type { LoginSession } from "@teachmate/auth";
import { QuestionContent } from "./QuestionContent";
import { ConceptSuggestionQueue, missingConceptLabel } from "./ConceptSuggestionQueue";
import { fieldInput, primaryButton, secondaryButton } from "./importReviewStyles";
import { useConceptSuggestions } from "./useConceptSuggestions";
import { useEntitlement } from "../subscription/useEntitlement";
import {
  downloadImportSource,
  extractQuestions,
  getQuestionImport,
  listQuestionImports,
  importFields,
  verifyImportedQuestion,
  verifyImportedQuestions,
  assignImportTaxonomy,
  discardImportedQuestion,
  retryQuestionImport,
  type ImportField,
  type QuestionImport,
  type SaveQuestionInput,
  type ImportStatus,
  type CognitiveLevel,
  type BulkImportResult,
} from "./api";
const fieldNames: Record<ImportField, string> = {
  content: "Nội dung",
  type: "Loại câu hỏi",
  options: "Lựa chọn",
  mediaFormula: "Hình ảnh / công thức",
  answer: "Đáp án / hướng dẫn chấm",
  taxonomy: "Môn học / mức độ / khái niệm",
};
const statuses: Record<ImportStatus, string> = {
  QUEUED: "Đang chờ",
  PROCESSING: "Đang xử lý",
  REVIEW_REQUIRED: "Cần duyệt",
  COMPLETED: "Hoàn tất",
  FAILED: "Thất bại",
  EXPIRED: "Đã hết hạn",
};
const statusClasses: Record<ImportStatus, string> = {
  QUEUED: "bg-app text-muted rounded px-2",
  PROCESSING: "bg-info/20 text-ink rounded px-2",
  REVIEW_REQUIRED: "bg-attention/20 text-ink rounded px-2",
  COMPLETED: "bg-success/10 text-success rounded px-2",
  FAILED: "bg-danger-soft text-danger rounded px-2",
  EXPIRED: "bg-app text-muted rounded px-2",
};
const errors: Record<string, string> = {
  UNSUPPORTED_FORMAT: "Hiện chỉ hỗ trợ Word (.docx). Hãy mở PDF bằng Word và lưu lại dạng .docx.",
  FILE_INVALID: "Tệp Word không hợp lệ hoặc bị hỏng.",
  ARCHIVE_UNSAFE: "Tệp vượt giới hạn giải nén hoặc có cấu trúc không an toàn.",
  NO_QUESTIONS_FOUND: "Không tìm thấy câu hỏi. Kiểm tra các nhãn Câu N.",
  TOO_MANY_QUESTIONS: "Tệp chứa hơn 100 câu hỏi.",
  TOO_MANY_IMAGES: "Tệp chứa hơn 50 ảnh. Hãy chia nhỏ tài liệu.",
  TEXT_TOO_LONG: "Tệp vượt quá 100.000 ký tự.",
  TIMEOUT: "Xử lý quá thời gian cho phép.",
  INTERNAL: "Chưa thể xử lý tệp. Bạn có thể thử lại.",
  IMPORT_QUOTA_EXCEEDED: "Bạn đang có 5 tệp chờ xử lý. Vui lòng đợi trước khi tải thêm.",
};
const resultNames: Record<BulkImportResult["result"], string> = {
  VERIFIED: "Đã xác minh",
  ALREADY_VERIFIED: "Đã xác minh trước đó",
  SKIPPED_UNRESOLVED: "Còn trường cần xử lý",
  SKIPPED_DUPLICATE: "Có nội dung trùng",
  SKIPPED_DISCARDED: "Đã loại",
  FAILED: "Không lưu được; hãy duyệt riêng",
};
export type ImportEditorProps = {
  initial: SaveQuestionInput | null;
  saving: boolean;
  onCancel: () => void;
  onSave: (input: SaveQuestionInput) => Promise<void>;
  importReview?: boolean;
  lockedConcepts?: { conceptId: string; name: string }[];
  saveDisabled?: boolean;
  saveHint?: ReactNode;
  error?: string;
  onInputChange?: (input: SaveQuestionInput) => void;
};
const caption = "text-muted mb-2 text-xs font-semibold uppercase tracking-wide";
const countPill = "bg-brand-soft text-brand ml-1.5 rounded-full px-1.5 text-xs font-bold";
type UploadOutcome = { fileName: string; ok: boolean; message: string };
type Filter = "all" | "unresolved" | "ready" | "VERIFIED" | "DISCARDED";
const importLockedMessage =
  "Gói hiện tại chưa bao gồm nhập câu hỏi từ file Word. Bạn vẫn có thể soạn câu hỏi thủ công.";

export function QuestionImportReview({
  baseUrl,
  session,
  workspaceId,
  Editor,
  onSaved,
  onBusyChange,
}: {
  baseUrl: string;
  session: LoginSession;
  workspaceId: string;
  Editor: ComponentType<ImportEditorProps>;
  onSaved: () => void;
  onBusyChange?: (busy: boolean) => void;
}) {
  const [batches, setBatches] = useState<QuestionImport[]>([]);
  // Existing imports stay readable; only new uploads depend on the plan (server is authoritative).
  const importGranted = useEntitlement(session, workspaceId).isFeatureGranted("QUESTION_IMPORT");
  const [batchId, setBatchId] = useState<string | null>(() =>
    new URLSearchParams(window.location.search).get("importId"),
  );
  const [discardIndex, setDiscardIndex] = useState<number | null>(null);
  const [pageFilter, setPageFilter] = useState<number | null | "all">("all");
  const [active, setActive] = useState<number | null>(null);
  const [verified, setVerified] = useState<ImportField[]>([]);
  const [draft, setDraft] = useState<SaveQuestionInput | null>(null);
  const [allowDuplicate, setAllowDuplicate] = useState(false);
  const [selected, setSelected] = useState<number[]>([]);
  const [filter, setFilter] = useState<Filter>("all");
  const [dragOver, setDragOver] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const [loadingBatches, setLoadingBatches] = useState(false);
  const [importBusy, setBusy] = useState(false);
  const [pendingAction, setPendingAction] = useState<"taxonomy" | "verification" | null>(null);
  const [error, setError] = useState("");
  const [uploads, setUploads] = useState<UploadOutcome[]>([]);
  const [results, setResults] = useState<BulkImportResult[]>([]);
  const [subject, setSubject] = useState("");
  const [level, setLevel] = useState<CognitiveLevel>("NHAN_BIET");
  const [concepts, setConcepts] = useState("");
  const [page, setPage] = useState(0);
  const batch = batches.find((b) => b.id === batchId);
  const put = useCallback(
    (b: QuestionImport) =>
      setBatches((old) =>
        [b, ...old.filter((item) => item.id !== b.id)].sort((a, b) =>
          b.createdAt.localeCompare(a.createdAt),
        ),
      ),
    [],
  );
  const conceptImportId =
    batch?.status === "REVIEW_REQUIRED" || batch?.status === "COMPLETED" ? batch.id : null;
  const conceptSuggestions = useConceptSuggestions(
    baseUrl,
    session,
    workspaceId,
    conceptImportId,
    put,
  );
  const busy = importBusy || conceptSuggestions.pending !== null;
  useEffect(() => {
    onBusyChange?.(busy);
  }, [busy, onBusyChange]);
  const refresh = useCallback(async () => {
    setLoadingBatches(true);
    try {
      const items = await listQuestionImports(baseUrl, session, workspaceId, undefined, page);
      setHasMore(items.length === 20);
      setBatches((old) => [
        ...items,
        ...old.filter((item) => !items.some((b) => b.id === item.id)),
      ]);
    } finally {
      setLoadingBatches(false);
    }
  }, [baseUrl, session, workspaceId, page]);
  useEffect(() => {
    let current = true;
    void refresh().catch((e) => {
      if (current) setError(messageOf(e));
    });
    return () => {
      current = false;
    };
  }, [refresh]);
  useEffect(() => {
    if (!batchId) return;
    let current = true;
    void getQuestionImport(baseUrl, session, workspaceId, batchId)
      .then((b) => {
        if (current) put(b);
      })
      .catch((e) => {
        if (current) setError(messageOf(e));
      });
    return () => {
      current = false;
    };
  }, [baseUrl, session, workspaceId, batchId, put]);
  const running = batches.some((b) => b.status === "QUEUED" || b.status === "PROCESSING");
  useEffect(() => {
    if (!running) return;
    const timer = window.setInterval(() => {
      void refresh().catch((e) => setError(messageOf(e)));
      if (batchId)
        void getQuestionImport(baseUrl, session, workspaceId, batchId)
          .then(put)
          .catch((e) => setError(messageOf(e)));
    }, 3000);
    return () => window.clearInterval(timer);
  }, [running, refresh, baseUrl, session, workspaceId, batchId, put]);
  function selectBatch(id: string) {
    setBatchId(id);
    setPageFilter("all");
    setFilter("all");
    setActive(null);
    setSelected([]);
    setResults([]);
    setError("");
    const params = new URLSearchParams(window.location.search);
    params.set("importId", id);
    window.history.replaceState(null, "", `${window.location.pathname}?${params}`);
  }
  async function action(
    task: () => Promise<void>,
    kind: "taxonomy" | "verification" | null = null,
  ) {
    setPendingAction(kind);
    setBusy(true);
    setError("");
    try {
      await task();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
      setPendingAction(null);
    }
  }
  async function upload(files: File[]) {
    if (files.length > 20) {
      setError("Chọn tối đa 20 tệp mỗi lần.");
      return;
    }
    setBusy(true);
    setError("");
    setUploads([]);
    const outcomes = await Promise.allSettled(
      files.map(async (file) => {
        if (!/\.docx$/i.test(file.name)) throw new Error(errors.UNSUPPORTED_FORMAT);
        if (file.size === 0 || file.size > 10 * 1024 * 1024)
          throw new Error("Chọn DOCX có nội dung và không quá 10 MB.");
        const b = await extractQuestions(baseUrl, session, workspaceId, file);
        put(b);
        return b;
      }),
    );
    setUploads(
      outcomes.map((r, i) => ({
        fileName: files[i].name,
        ok: r.status === "fulfilled",
        message: r.status === "fulfilled" ? "Đã nhận" : messageOf(r.reason),
      })),
    );
    const first = outcomes.find((r) => r.status === "fulfilled");
    if (first?.status === "fulfilled") selectBatch(first.value.id);
    setBusy(false);
  }
  async function save(question: SaveQuestionInput) {
    if (!batch || active === null || batch.candidates[active]?.status !== "PENDING") return;
    if (blockers.length) return;
    await action(async () => {
      await verifyImportedQuestion(
        baseUrl,
        session,
        workspaceId,
        batch.id,
        active,
        question,
        checked,
        allowDuplicate,
      );
      const updated = await getQuestionImport(baseUrl, session, workspaceId, batch.id);
      put(updated);
      const position = reviewable.indexOf(active);
      const next = reviewable
        .slice(position + 1)
        .find((i) => updated.candidates[i]?.status === "PENDING");
      if (next !== undefined) review(next);
      else setActive(null);
      onSaved();
    });
  }
  const candidate = active === null ? null : batch?.candidates[active];
  const confirmed = conceptSuggestions.queue?.items.find(
    (item) => item.candidateIndex === active,
  )?.confirmed;
  const lockedConcepts = candidate?.conceptIds?.map((conceptId) => ({
    conceptId,
    name: conceptSuggestions.queue
      ? (confirmed?.find((row) => row.conceptId === conceptId)?.label?.name ?? missingConceptLabel)
      : "Tên khái niệm chưa tải được",
  }));
  const initial: SaveQuestionInput | null = candidate
    ? {
        content: candidate.content,
        type: candidate.type ?? "MULTIPLE_CHOICE",
        answerItems: candidate.answerItems,
        shortAnswer: candidate.shortAnswer,
        shortAnswerMaxLength: candidate.shortAnswerMaxLength,
        gradingGuide: candidate.type === "ESSAY" ? candidate.gradingGuide : null,
        subject: candidate.subject ?? "",
        expectedTimeSeconds: candidate.expectedTimeSeconds ?? 60,
        cognitiveLevel: candidate.cognitiveLevel ?? "NHAN_BIET",
        source: batch?.fileName,
        visibility: "PRIVATE",
        concepts: candidate.concepts,
      }
    : null;
  // A field ticked earlier stops counting as checked once the draft breaks it again.
  const problems = new Map(
    importFields.flatMap((f) => {
      const problem = fieldProblem(f, draft, Boolean(lockedConcepts?.length));
      return problem ? [[f, problem] as const] : [];
    }),
  );
  const checked = verified.filter((f) => !problems.has(f));
  const blockers = [
    ...[...problems.keys()].map((f) => `${shortFieldNames[f]}: ${problems.get(f)}`),
    ...(checked.length < importFields.length
      ? [`Còn ${importFields.length - checked.length} trường chưa xác minh`]
      : []),
    ...(candidate?.duplicateOf && !allowDuplicate
      ? ["Cần xác nhận giữ bản trùng trước khi lưu."]
      : []),
  ];
  const ready = selected.filter((i) => {
    const q = batch?.candidates[i];
    return q?.status === "PENDING" && q.unresolved.length === 0 && q.duplicateOf === null;
  });
  const visibleIndexes =
    batch?.candidates.flatMap((q, i) =>
      matchesFilter(q, filter) && (pageFilter === "all" || q.pageStart === pageFilter) ? [i] : [],
    ) ?? [];
  visibleIndexes.sort((a, b) => {
    const qa = batch!.candidates[a],
      qb = batch!.candidates[b];
    return (
      (qa.pageStart ?? Infinity) - (qb.pageStart ?? Infinity) ||
      (qa.section ?? "").localeCompare(qb.section ?? "") ||
      a - b
    );
  });
  const reviewable = visibleIndexes.filter((i) => batch?.candidates[i].status === "PENDING");
  function review(index: number) {
    setActive(index);
    setVerified([]);
    setDraft(null);
    setAllowDuplicate(false);
    setError("");
  }
  const isReview = batch?.status === "REVIEW_REQUIRED" || batch?.status === "COMPLETED";
  const reviewed = batch?.candidates.filter((q) => q.status !== "PENDING").length ?? 0;
  return (
    <section
      className="border-line bg-paper min-w-0 rounded-2xl border p-5 shadow-sm"
      aria-label="Nhập câu hỏi từ tài liệu"
    >
      <h2 className="text-xl font-bold">Nhập câu hỏi từ Word</h2>
      <div
        role="group"
        aria-label="Khu vực tải tệp Word"
        aria-disabled={busy}
        className={`mt-4 rounded-xl border-2 border-dashed p-4 ${busy ? "border-line bg-app opacity-60" : dragOver ? "border-brand bg-brand/10 ring-brand ring-2" : "border-brand bg-brand-soft"}`}
        onDragEnter={(e) => {
          e.preventDefault();
          if (!busy) setDragOver(true);
        }}
        onDragOver={(e) => {
          e.preventDefault();
          if (!busy) setDragOver(true);
        }}
        onDragLeave={(e) => {
          if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setDragOver(false);
        }}
        onDrop={(e) => {
          e.preventDefault();
          setDragOver(false);
          if (busy) setError("Đang xử lý tệp, vui lòng đợi.");
          else if (!importGranted) setError(importLockedMessage);
          else void upload(Array.from(e.dataTransfer.files));
        }}
      >
        <p>
          {busy
            ? "Đang xử lý tệp, vui lòng đợi."
            : dragOver
              ? "Thả tệp Word để tải lên."
              : "Kéo thả tệp .docx vào đây"}
        </p>
        <label
          className={`bg-brand focus-within:outline-brand mt-4 inline-block rounded-md px-4 py-2 font-semibold text-white focus-within:outline-2 ${importGranted ? "cursor-pointer hover:brightness-95" : "cursor-not-allowed opacity-50"}`}
        >
          <span aria-hidden="true">Chọn tệp Word</span>
          <span className="sr-only">Tài liệu Word</span>
          <input
            aria-label="Tài liệu Word"
            type="file"
            accept=".docx"
            multiple
            disabled={busy || !importGranted}
            className="sr-only"
            aria-describedby={importGranted ? "import-help" : "import-help import-locked"}
            onChange={(e) => {
              const files = Array.from(e.target.files ?? []);
              e.target.value = "";
              if (files.length) void upload(files);
            }}
          />
        </label>
        <p id="import-help" className="text-muted mt-3 text-sm">
          Tối đa 20 tệp · 10 MB/tệp · 100 câu/tệp
        </p>
        {!importGranted && (
          <p id="import-locked" className="mt-2 text-sm font-semibold text-amber-800">
            {importLockedMessage}
          </p>
        )}
      </div>
      <details className="mt-3 text-sm">
        <summary className="text-brand cursor-pointer font-semibold">Hướng dẫn định dạng</summary>
        <p className="text-muted mt-2">
          Dùng nhãn Câu N.; PHẦN I (trắc nghiệm), PHẦN II (đúng/sai), PHẦN III (trả lời ngắn). Ghi
          phương án A/B/C/D và dòng Đáp án: B hoặc Đáp án: 4. Chèn ngắt trang trong Word để xác định
          trang.
        </p>
        <a
          className="text-brand mt-1 inline-block underline"
          href="/question-import-template.docx"
          download
        >
          Tải file mẫu
        </a>
      </details>
      {busy && (
        <p
          role="status"
          className="bg-brand-soft text-brand mt-3 inline-flex items-center gap-2 rounded-full px-3 py-1 text-sm font-semibold"
        >
          Đang xử lý…
        </p>
      )}
      {error && !candidate && (
        <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3">
          {error}
        </p>
      )}
      {uploads.length > 0 && (
        <ul aria-label="Kết quả tải tệp">
          {uploads.map((outcome, i) => (
            <li className="border-line mt-2 rounded-md border p-3" key={i}>
              <span className="break-words font-semibold">{outcome.fileName}</span>
              <span
                className={`${outcome.ok ? "bg-success/10 text-success" : "bg-danger-soft text-danger"} ml-2 rounded px-2 py-1 text-sm`}
              >
                {outcome.ok ? "Đã nhận" : "Lỗi"}
              </span>
              {!outcome.ok && <p className="text-danger mt-2">{outcome.message}</p>}
            </li>
          ))}
        </ul>
      )}
      <ul aria-label="Danh sách bản nhập" className="mt-4 space-y-2">
        {batches.map((b) => (
          <li key={b.id}>
            <Button
              className={secondaryButton}
              type="button"
              disabled={busy}
              aria-pressed={b.id === batchId}
              onClick={() => selectBatch(b.id)}
            >
              {b.fileName} ·{" "}
              <span className="bg-paper inline-flex rounded">
                <span className={statusClasses[b.status]}>{statuses[b.status]}</span>
              </span>
            </Button>
            <p className="text-muted mt-1 text-sm">
              {(b.status === "REVIEW_REQUIRED" || b.status === "COMPLETED") && (
                <>{b.candidates.length} câu · </>
              )}
              {new Date(b.createdAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}
            </p>
          </li>
        ))}
      </ul>
      {hasMore && (
        <Button
          className={`${secondaryButton} mt-3`}
          type="button"
          disabled={busy || loadingBatches}
          onClick={() => {
            setLoadingBatches(true);
            setPage((p) => p + 1);
          }}
        >
          Xem thêm bản nhập
        </Button>
      )}
      {batch && (
        <>
          <p
            role="status"
            aria-live="polite"
            className={
              batch.status === "QUEUED" || batch.status === "PROCESSING"
                ? "bg-brand-soft text-brand mt-4 flex items-center gap-3 rounded-xl p-3 font-semibold"
                : "sr-only"
            }
          >
            {(batch.status === "QUEUED" || batch.status === "PROCESSING") && (
              <span
                aria-hidden="true"
                className="border-brand inline-block size-5 shrink-0 rounded-full border-2 border-t-transparent motion-safe:animate-spin"
              />
            )}
            {processingLabel(batch)}
          </p>
          {batch.sourcePurgedAt && (
            <p role="status" className="bg-app text-muted mt-4 rounded-xl p-3 text-sm">
              Tệp nguồn và ảnh tạm đã hết thời hạn lưu trữ. Các câu đã lưu vẫn còn trong ngân hàng.
            </p>
          )}
          {isReview && (
            <>
              <div className="mt-5 flex flex-wrap items-end gap-x-4 gap-y-2">
                <label className="min-w-48 flex-1 text-sm font-semibold">
                  Đã duyệt {reviewed}/{batch.candidates.length}
                  <progress
                    className="[&::-moz-progress-bar]:bg-brand [&::-webkit-progress-bar]:bg-app [&::-webkit-progress-value]:bg-brand mt-2 block h-2 w-full overflow-hidden rounded-full"
                    aria-label="Tiến độ duyệt"
                    value={reviewed}
                    max={batch.candidates.length || 1}
                  />
                </label>
                <Button
                  className={`${secondaryButton} text-sm`}
                  aria-label="Tải tài liệu gốc để đối chiếu"
                  type="button"
                  disabled={busy || !!batch.sourcePurgedAt}
                  onClick={() =>
                    void action(async () => {
                      const blob = await downloadImportSource(
                        baseUrl,
                        session,
                        workspaceId,
                        batch.id,
                      );
                      const url = URL.createObjectURL(blob);
                      const link = document.createElement("a");
                      link.href = url;
                      link.download = batch.fileName;
                      link.click();
                      setTimeout(() => URL.revokeObjectURL(url), 1000);
                    })
                  }
                >
                  Tải tài liệu gốc
                </Button>
              </div>
            </>
          )}
          {batch.status === "FAILED" && !batch.sourcePurgedAt && (
            <div role="alert" className="mt-3 space-y-3">
              <p>{errors[batch.errorCode ?? "INTERNAL"] ?? errors.INTERNAL}</p>
              <Button
                className={secondaryButton}
                type="button"
                disabled={busy || batch.manualRetries >= 3}
                onClick={() =>
                  void action(async () =>
                    put(await retryQuestionImport(baseUrl, session, workspaceId, batch.id)),
                  )
                }
              >
                Thử lại ({batch.manualRetries}/3)
              </Button>
            </div>
          )}
          {batch && conceptImportId && (
            <ConceptSuggestionQueue
              key={conceptImportId}
              session={session}
              workspaceId={workspaceId}
              candidates={batch.candidates}
              state={conceptSuggestions}
              disabled={importBusy}
            />
          )}
          {batch.candidates.length > 0 && (
            <>
              <div className="border-line divide-line mt-5 divide-y rounded-xl border">
                <div className="min-w-0 p-3">
                  <p aria-hidden="true" className={caption}>
                    Trang (ước lượng)
                  </p>
                  <nav
                    aria-label="Trang tài liệu"
                    className="flex gap-2 overflow-x-auto pb-1 sm:flex-wrap sm:overflow-visible sm:pb-0"
                  >
                    <Button
                      className={`${secondaryButton} shrink-0 whitespace-nowrap`}
                      type="button"
                      aria-pressed={pageFilter === "all"}
                      aria-label="Tất cả trang"
                      onClick={() => setPageFilter("all")}
                    >
                      Tất cả
                    </Button>
                    {pageGroups(batch.candidates).map((group) => (
                      <Button
                        key={group.page ?? "unknown"}
                        className={`${secondaryButton} shrink-0 whitespace-nowrap`}
                        type="button"
                        aria-pressed={pageFilter === group.page}
                        aria-label={`${group.page === null ? "Chưa xác định trang" : `Trang ${group.page} (ước lượng)`} (${group.indexes.length} câu)`}
                        onClick={() => setPageFilter(group.page)}
                      >
                        {group.page === null ? "Chưa rõ trang" : `Trang ${group.page}`}
                        <span className={countPill}>{group.indexes.length}</span>
                      </Button>
                    ))}
                  </nav>
                </div>
                <div className="p-3">
                  <p aria-hidden="true" className={caption}>
                    Trạng thái
                  </p>
                  <nav aria-label="Lọc câu" className="flex flex-wrap gap-2">
                    {(
                      [
                        ["all", "Tất cả"],
                        ["unresolved", "Cần xử lý"],
                        ["ready", "Sẵn sàng"],
                        ["VERIFIED", "Đã xác minh"],
                        ["DISCARDED", "Đã loại"],
                      ] as const
                    ).map(([value, label]) => {
                      const count = batch.candidates.filter((q) => matchesFilter(q, value)).length;
                      return (
                        <Button
                          className={secondaryButton}
                          type="button"
                          key={value}
                          aria-pressed={filter === value}
                          aria-label={`${label} (${count})`}
                          onClick={() => setFilter(value)}
                        >
                          {label}
                          <span className={countPill}>{count}</span>
                        </Button>
                      );
                    })}
                  </nav>
                </div>
              </div>
              <UnresolvedSummary candidates={batch.candidates} />
              <Button
                className={`${secondaryButton} mt-3 text-sm`}
                aria-label="Chọn tất cả câu đang lọc"
                type="button"
                disabled={
                  busy || !visibleIndexes.some((i) => batch.candidates[i].status === "PENDING")
                }
                onClick={() =>
                  setSelected((old) => [
                    ...new Set([
                      ...old,
                      ...visibleIndexes.filter((i) => batch.candidates[i].status === "PENDING"),
                    ]),
                  ])
                }
              >
                Chọn tất cả
              </Button>
              {selected.length > 0 && (
                <fieldset
                  disabled={busy}
                  aria-label="Thao tác hàng loạt"
                  className="border-line bg-paper sticky top-16 z-20 mt-4 max-h-[calc(100dvh-6rem)] min-w-0 space-y-3 overflow-y-auto rounded-xl border p-3 shadow-sm"
                >
                  <legend className="float-left w-full text-sm font-semibold">
                    Đã chọn {selected.length} câu
                  </legend>
                  <div className="clear-both flex flex-wrap gap-2">
                    <Button
                      className={primaryButton}
                      type="button"
                      disabled={!ready.length}
                      onClick={() =>
                        void action(async () => {
                          const r = await verifyImportedQuestions(
                            baseUrl,
                            session,
                            workspaceId,
                            batch.id,
                            selected,
                          );
                          setResults(r);
                          setSelected([]);
                          put(await getQuestionImport(baseUrl, session, workspaceId, batch.id));
                          onSaved();
                        }, "verification")
                      }
                    >
                      {pendingAction === "verification"
                        ? "Đang xác minh…"
                        : `Xác minh ${ready.length} câu sẵn sàng`}
                    </Button>
                    <Button
                      className={secondaryButton}
                      type="button"
                      disabled={busy}
                      onClick={() => setSelected([])}
                    >
                      Bỏ chọn
                    </Button>
                  </div>
                  <details>
                    <summary className="text-brand cursor-pointer rounded-md py-1 font-semibold">
                      Phân loại các câu đã chọn
                    </summary>
                    <div className="mt-3 grid gap-3 sm:grid-cols-3">
                      <label className="block text-sm font-medium">
                        Môn học
                        <SubjectInput
                          aria-label="Môn học hàng loạt"
                          className={fieldInput}
                          value={subject}
                          onChange={(e) => setSubject(e.target.value)}
                        />
                      </label>
                      <label className="block text-sm font-medium">
                        Mức nhận thức
                        <select
                          className={fieldInput}
                          aria-label="Mức nhận thức hàng loạt"
                          value={level}
                          onChange={(e) => setLevel(e.target.value as CognitiveLevel)}
                        >
                          <option value="NHAN_BIET">Nhận biết</option>
                          <option value="THONG_HIEU">Thông hiểu</option>
                          <option value="VAN_DUNG">Vận dụng</option>
                          <option value="VAN_DUNG_CAO">Vận dụng cao</option>
                        </select>
                      </label>
                      <label className="block text-sm font-medium">
                        Khái niệm
                        <input
                          className={fieldInput}
                          placeholder="Cách nhau bằng dấu phẩy"
                          aria-label="Khái niệm hàng loạt"
                          value={concepts}
                          onChange={(e) => setConcepts(e.target.value)}
                        />
                      </label>
                      <Button
                        className={`${primaryButton} justify-self-start sm:col-span-3`}
                        type="button"
                        disabled={!selected.length || !subject || !concepts.trim()}
                        onClick={() =>
                          void action(async () => {
                            put(
                              await assignImportTaxonomy(baseUrl, session, workspaceId, batch.id, {
                                candidateIndexes: selected,
                                subject,
                                cognitiveLevel: level,
                                concepts: concepts
                                  .split(",")
                                  .map((s) => s.trim())
                                  .filter(Boolean),
                              }),
                            );
                            setActive(null);
                          }, "taxonomy")
                        }
                      >
                        {pendingAction === "taxonomy" ? "Đang gán…" : "Gán phân loại"}
                      </Button>
                    </div>
                  </details>
                </fieldset>
              )}
              <ul aria-label="Kết quả xác minh hàng loạt" className="mt-4 space-y-2 empty:hidden">
                {results.map((r) => (
                  <li
                    className={
                      r.result === "VERIFIED" || r.result === "ALREADY_VERIFIED"
                        ? "bg-success/10 text-success rounded p-2"
                        : "bg-danger-soft text-danger rounded p-2"
                    }
                    key={r.index}
                  >
                    Câu {r.index + 1}: {resultNames[r.result]}
                  </li>
                ))}
              </ul>
              <ol className="mt-2 space-y-2">
                {visibleIndexes.map((index, position) => {
                  const q = batch.candidates[index];
                  const previous = batch.candidates[visibleIndexes[position - 1]];
                  const startsGroup =
                    !previous ||
                    previous.pageStart !== q.pageStart ||
                    previous.section !== q.section;
                  return (
                    <li key={index}>
                      {startsGroup && (
                        <h3 className={`${caption} mt-4`}>
                          {q.pageStart === null
                            ? "Chưa xác định trang"
                            : `Trang ${q.pageStart} (ước lượng)`}
                          {q.section ? ` · Phần ${q.section}` : ""}
                        </h3>
                      )}
                      <div className="border-line flex flex-wrap items-start gap-3 rounded-xl border p-3">
                        <input
                          type="checkbox"
                          className="mt-1 size-4 shrink-0"
                          aria-label={`Chọn câu ${index + 1}`}
                          disabled={busy || q.status !== "PENDING"}
                          checked={selected.includes(index)}
                          onChange={(e) =>
                            setSelected((old) =>
                              e.target.checked ? [...old, index] : old.filter((i) => i !== index),
                            )
                          }
                        />
                        <div className="min-w-0 flex-1">
                          <QuestionContent
                            value={q.content}
                            session={session}
                            workspaceId={workspaceId}
                          />
                          <p className="mt-2 flex flex-wrap gap-2 text-xs font-semibold">
                            {q.pageStart != null &&
                              q.pageEnd != null &&
                              q.pageEnd !== q.pageStart && (
                                <span className="bg-app text-muted rounded-full px-2 py-0.5">
                                  Trang {q.pageStart}–{q.pageEnd}
                                </span>
                              )}
                            {q.status === "VERIFIED" ? (
                              <span className="bg-success/10 text-success rounded-full px-2 py-0.5">
                                Đã lưu
                              </span>
                            ) : q.status === "DISCARDED" ? (
                              <span className="bg-app text-muted rounded-full px-2 py-0.5">
                                Đã loại
                              </span>
                            ) : q.unresolved.length > 0 ? (
                              <span
                                className="bg-attention/20 text-ink rounded-full px-2 py-0.5"
                                title={q.unresolved.map((f) => unresolvedReasons[f]).join("\n")}
                              >
                                Cần xử lý: {q.unresolved.map((f) => shortFieldNames[f]).join(", ")}
                              </span>
                            ) : (
                              !q.duplicateOf && (
                                <span className="bg-success/10 text-success rounded-full px-2 py-0.5">
                                  Sẵn sàng
                                </span>
                              )
                            )}
                            {q.duplicateOf && (
                              <span className="bg-danger-soft text-danger rounded-full px-2 py-0.5">
                                {duplicateLabel(q.duplicateOf)}
                              </span>
                            )}
                          </p>
                        </div>
                        {q.status === "PENDING" && (
                          <div className="flex shrink-0 basis-full gap-2 pl-7 sm:basis-auto sm:pl-0">
                            <Button
                              className={`${secondaryButton} text-sm`}
                              aria-label={`Duyệt câu ${index + 1}`}
                              type="button"
                              disabled={busy}
                              onClick={() => review(index)}
                            >
                              Duyệt
                            </Button>
                            <Button
                              className="text-muted enabled:hover:bg-danger-soft enabled:hover:text-danger rounded-md px-3 py-2 text-sm font-semibold disabled:opacity-50"
                              aria-label={`Loại câu ${index + 1}`}
                              type="button"
                              disabled={busy}
                              onClick={() => setDiscardIndex(index)}
                            >
                              Loại
                            </Button>
                          </div>
                        )}
                      </div>
                    </li>
                  );
                })}
              </ol>
            </>
          )}
        </>
      )}
      {candidate && (
        <QuestionModal
          label={`Duyệt câu ${(active ?? 0) + 1}`}
          preserveFocusOnLabelChange
          busy={busy}
          onClose={() => {
            if (!busy) setActive(null);
          }}
        >
          <div className="flex flex-wrap gap-3 p-4">
            <Button
              className={secondaryButton}
              type="button"
              disabled={busy || reviewable.indexOf(active!) <= 0}
              onClick={() => review(reviewable[reviewable.indexOf(active!) - 1])}
            >
              Câu trước
            </Button>
            <Button
              className={secondaryButton}
              type="button"
              disabled={
                busy ||
                reviewable.indexOf(active!) < 0 ||
                reviewable.indexOf(active!) >= reviewable.length - 1
              }
              onClick={() => review(reviewable[reviewable.indexOf(active!) + 1])}
            >
              Câu sau
            </Button>
          </div>
          <div className="grid min-w-0 gap-5 p-4 lg:grid-cols-2">
            <div className="min-w-0 break-words lg:sticky lg:top-20 lg:self-start">
              <h3 className={caption}>Bản gốc</h3>
              <p className="text-muted mb-2 text-sm">
                {batch?.fileName}
                {candidate.pageStart !== null && ` · Trang ${candidate.pageStart}`}
              </p>
              <QuestionContent
                value={candidate.content}
                session={session}
                workspaceId={workspaceId}
              />
              {candidate.answerItems.map((item, i) => (
                <QuestionContent
                  key={i}
                  value={`${item.itemKey}. ${item.content}`}
                  session={session}
                  workspaceId={workspaceId}
                />
              ))}
              {candidate.shortAnswer && <p>Đáp án: {candidate.shortAnswer}</p>}
              {candidate.gradingGuide && (
                <>
                  <h4 className={`${caption} mt-4`}>Lời giải</h4>
                  <QuestionContent
                    value={candidate.gradingGuide}
                    session={session}
                    workspaceId={workspaceId}
                  />
                </>
              )}
            </div>
            <div className="min-w-0">
              {candidate.status !== "PENDING" ? (
                <p role="status" className="bg-app rounded p-3">
                  {candidate.status === "VERIFIED"
                    ? "Câu này đã xác minh và lưu. Chỉ xem lại."
                    : "Câu này đã loại. Chỉ xem lại."}
                </p>
              ) : (
                <>
                  <div className="flex items-center justify-between gap-3">
                    <h3 className={`${caption} mb-0`}>
                      Kiểm tra {checked.length}/{importFields.length} trường
                    </h3>
                    <Button
                      className="text-brand enabled:hover:bg-brand-soft rounded-md px-2 py-1 text-sm font-semibold disabled:opacity-50"
                      type="button"
                      disabled={busy}
                      onClick={() => setVerified(importFields.filter((f) => !problems.has(f)))}
                    >
                      Đã kiểm tra tất cả
                    </Button>
                  </div>
                  <ul className="mt-2 space-y-1.5">
                    {[...importFields]
                      .sort(
                        (a, b) =>
                          Number(candidate.unresolved.includes(b)) -
                          Number(candidate.unresolved.includes(a)),
                      )
                      .map((field) => {
                        const problem = problems.get(field);
                        const done = checked.includes(field);
                        const unresolved = candidate.unresolved.includes(field);
                        const hint =
                          problem ?? (unresolved && !done ? unresolvedReasons[field] : null);
                        return (
                          <li
                            key={field}
                            className={`flex flex-wrap items-center gap-x-3 gap-y-1 rounded-lg border px-3 py-2 ${done ? "border-success/30 bg-success/10" : unresolved || problem ? "border-danger/30 bg-danger-soft" : "border-line"}`}
                          >
                            <Button
                              type="button"
                              className="border-brand aria-pressed:bg-brand flex size-6 shrink-0 items-center justify-center rounded border text-sm font-bold disabled:opacity-50 aria-pressed:text-white"
                              aria-label={`${done ? "✓ Đã kiểm tra" : "Đánh dấu đã kiểm tra"}: ${fieldNames[field]}`}
                              aria-pressed={done}
                              aria-describedby={hint ? `field-hint-${field}` : undefined}
                              disabled={busy || !!problem}
                              onClick={() =>
                                setVerified((old) =>
                                  old.includes(field)
                                    ? old.filter((f) => f !== field)
                                    : [...old, field],
                                )
                              }
                            >
                              {done ? "✓" : ""}
                            </Button>
                            <span className="min-w-0 flex-1">
                              {fieldNames[field]}
                              {unresolved && !done && (
                                <span className="text-danger ml-2 text-xs font-semibold">
                                  Cần xử lý
                                </span>
                              )}
                            </span>
                            <span
                              title="Độ tin cậy khi trích xuất"
                              className={`${confidenceClass(candidate.confidence[field])} rounded px-2 py-0.5 text-xs font-semibold`}
                            >
                              {Math.round(candidate.confidence[field] * 100)}%
                            </span>
                            {hint && (
                              <p
                                id={`field-hint-${field}`}
                                className={`basis-full pl-9 text-xs ${problem ? "text-danger font-semibold" : "text-muted"}`}
                              >
                                {hint}
                              </p>
                            )}
                          </li>
                        );
                      })}
                  </ul>
                  {candidate.duplicateOf && (
                    <label className="mt-4 flex flex-wrap items-center gap-3">
                      <input
                        type="checkbox"
                        disabled={busy}
                        aria-label="Tôi xác nhận giữ bản trùng nếu được phát hiện"
                        checked={allowDuplicate}
                        onChange={(e) => setAllowDuplicate(e.target.checked)}
                      />
                      Tôi xác nhận giữ bản trùng nếu được phát hiện
                      {candidate.duplicateOf.startsWith("candidate:") ? (
                        <Button
                          className={secondaryButton}
                          type="button"
                          disabled={busy}
                          onClick={() => {
                            const index = Number(candidate.duplicateOf!.split(":")[1]);
                            if (batch?.candidates[index]) review(index);
                          }}
                        >
                          Xem câu trùng trong bản nhập
                        </Button>
                      ) : (
                        <a
                          className="text-brand underline"
                          href={`/questions?questionId=${encodeURIComponent(candidate.duplicateOf)}`}
                          target="_blank"
                          rel="noreferrer"
                        >
                          Xem câu bị trùng
                        </a>
                      )}
                    </label>
                  )}
                  <Editor
                    key={`${batch?.id}:${active}`}
                    initial={initial}
                    importReview
                    lockedConcepts={lockedConcepts}
                    saving={busy}
                    saveDisabled={candidate.status !== "PENDING" || blockers.length > 0}
                    error={error}
                    onInputChange={setDraft}
                    saveHint={
                      blockers.length > 0 && (
                        <ul
                          role="status"
                          aria-label="Lý do chưa lưu được"
                          className="mt-3 space-y-1"
                        >
                          {blockers.map((b) => (
                            <li key={b} className="text-danger text-sm">
                              {b}
                            </li>
                          ))}
                        </ul>
                      )
                    }
                    onCancel={() => setActive(null)}
                    onSave={save}
                  />
                </>
              )}
            </div>
          </div>
        </QuestionModal>
      )}
      <AnimatePresence>
        {discardIndex !== null && (
          <ConfirmDialog
            title={`Loại câu ${discardIndex + 1}?`}
            description="Câu này sẽ không được lưu vào ngân hàng. Các câu khác không bị ảnh hưởng."
            confirmLabel="Xác nhận loại câu"
            busy={busy}
            onCancel={() => setDiscardIndex(null)}
            onConfirm={() =>
              void action(async () => {
                if (!batch) return;
                put(
                  await discardImportedQuestion(
                    baseUrl,
                    session,
                    workspaceId,
                    batch.id,
                    discardIndex,
                  ),
                );
                setSelected((old) => old.filter((i) => i !== discardIndex));
                setDiscardIndex(null);
              })
            }
          />
        )}
      </AnimatePresence>
    </section>
  );
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể xử lý tài liệu.";
}
function UnresolvedSummary({ candidates }: { candidates: QuestionImport["candidates"] }) {
  const { pending, counts } = unresolvedCounts(candidates);
  if (!counts.size) return null;
  const answer = counts.get("answer") ?? 0;
  const taxonomy = counts.get("taxonomy") ?? 0;
  return (
    <div
      role="note"
      className="bg-attention/10 border-attention/40 mt-3 rounded-xl border p-3 text-sm"
    >
      <p className="font-semibold">
        Cần xử lý:{" "}
        {[...counts].map(([field, count]) => `${shortFieldNames[field]} ${count} câu`).join(" · ")}
      </p>
      <ul className="text-muted mt-1 list-disc space-y-0.5 pl-5">
        {answer > 1 && answer === pending && (
          <li>
            Tất cả {answer} câu đều chưa có đáp án. Có thể đây là bản đề không kèm đáp án: chọn đáp
            án khi duyệt từng câu, hoặc tải lên bản có đáp án.
          </li>
        )}
        {taxonomy > 0 && (
          <li>
            Mức nhận thức và khái niệm luôn cần giáo viên gán. Bấm "Chọn tất cả" rồi dùng "Phân loại
            các câu đã chọn" để gán một lần.
          </li>
        )}
      </ul>
    </div>
  );
}
