import { QuestionModal } from "./QuestionModal";
import { SubjectInput } from "./SubjectInput";
import { Button } from "@teachmate/ui";
import { SearchFilterForm } from "../../components/SearchFilterForm";
import {
  useCallback,
  useId,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
  type SyntheticEvent,
} from "react";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { ApiError } from "@teachmate/api-client";
import { motion } from "framer-motion";
import {
  createQuestion,
  transitionQuestionLifecycle,
  getQuestion,
  getQuestionAudit,
  getQuestionRevision,
  type QuestionRevision,
  searchQuestions,
  updateQuestion,
  type CognitiveLevel,
  type EmpiricalDifficulty,
  type QuestionExposure,
  type AnswerItem,
  type Question,
  type QuestionFilters,
  type QuestionPage,
  type QuestionLifecycle,
  type QuestionQuality,
  type QuestionVisibility,
  type QuestionAuditEntry,
  type SaveQuestionInput,
  type QuestionType,
} from "./api";
import { QuestionContent, QuestionContentEditor } from "./QuestionContent";
import { ConceptPicker, type SelectedConcept } from "./ConceptPicker";
import { QuestionConcepts } from "./QuestionConcepts";
import { ConceptFilter } from "./ConceptFilter";
import {
  questionInput,
  sameQuestionInput,
  mergeQuestionInput,
  questionEditKeys,
  questionFieldChanged,
  conceptSelectionText,
  conceptValidationMessage,
  type QuestionDraft,
  type QuestionEditKey,
} from "./questionForm";
import { QuestionImportReview, type ImportEditorProps } from "./QuestionImportReview";
import { QuestionTypePreview } from "./QuestionTypePreview";
import { availableTransitions, canEditQuestion } from "./lifecycle";
import { QuestionDeleteAction } from "./QuestionDeleteAction";
import { QuestionUsageStatisticsPanel } from "./QuestionUsageStatisticsPanel";
import { HandoverIcon, QuestionHandoverActions } from "./QuestionHandoverActions";
import type { HandoverAction } from "./useQuestionHandover";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const difficultyNames: Record<EmpiricalDifficulty, string> = {
  INSUFFICIENT_DATA: "Chưa đủ dữ liệu",
  HARD: "Khó",
  MEDIUM: "Trung bình",
  EASY: "Dễ",
};
const cognitiveNames: Record<CognitiveLevel, string> = {
  NHAN_BIET: "Nhận biết",
  THONG_HIEU: "Thông hiểu",
  VAN_DUNG: "Vận dụng",
  VAN_DUNG_CAO: "Vận dụng cao",
};
const cognitiveBadgeClasses: Record<CognitiveLevel, string> = {
  NHAN_BIET: "bg-blue-100 text-blue-700 ring-blue-200",
  THONG_HIEU: "bg-teal-100 text-teal-700 ring-teal-200",
  VAN_DUNG: "bg-amber-100 text-amber-800 ring-amber-200",
  VAN_DUNG_CAO: "bg-rose-100 text-rose-700 ring-rose-200",
};
const typeNames: Record<QuestionType, string> = {
  MULTIPLE_CHOICE: "Trắc nghiệm nhiều lựa chọn",
  TRUE_FALSE: "Trắc nghiệm đúng / sai",
  SHORT_ANSWER: "Trả lời ngắn",
  ESSAY: "Tự luận",
};
const lifecycleNames: Record<QuestionLifecycle, string> = {
  PILOT: "Thử nghiệm",
  CALIBRATED: "Đã hiệu chuẩn",
  PRODUCTION: "Đang sử dụng",
  RETIRED: "Ngừng sử dụng",
  DRAFT: "Nháp",
  READY: "Sẵn sàng",
  REVIEW: "Chờ duyệt",
  APPROVED: "Đã duyệt",
  ARCHIVED: "Đã lưu trữ",
};
const qualityNames: Record<QuestionQuality, string> = {
  INSUFFICIENT_DATA: "Chưa đủ dữ liệu",
  SUFFICIENT_SAMPLE: "Đủ cỡ mẫu thực nghiệm",
};
const exposureNames: Record<QuestionExposure, string> = {
  UNUSED: "Chưa sử dụng",
  USED: "Đã có lượt làm",
};
const visibilityNames: Record<QuestionVisibility, string> = {
  PRIVATE: "Riêng tư",
  ORGANIZATION: "Tổ chức",
  PLATFORM: "Nền tảng",
  LICENSED: "Nội dung cấp phép",
};
const userManagedVisibilities: QuestionVisibility[] = ["PRIVATE", "ORGANIZATION", "PLATFORM"];
const defaultPageSize = 20;

function filtersFromUrl(): QuestionFilters {
  const params = new URLSearchParams(window.location.search);
  const page = Number(params.get("page") ?? 0);
  const size = Number(params.get("size") ?? defaultPageSize);
  const cognitiveLevel = params.get("cognitiveLevel") as CognitiveLevel | null;
  const conceptId = params.get("conceptId") ?? "";
  return {
    query: params.get("q") || undefined,
    subject: params.get("subject") || undefined,
    conceptId: /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(conceptId)
      ? conceptId.toLowerCase()
      : undefined,
    difficulty: (params.get("difficulty") as EmpiricalDifficulty | null) || undefined,
    cognitiveLevel: cognitiveLevel || undefined,
    lifecycle: (params.get("lifecycle") as QuestionLifecycle | null) || undefined,
    quality: (params.get("quality") as QuestionQuality | null) || undefined,
    exposure: (params.get("exposure") as QuestionExposure | null) || undefined,
    visibility: (params.get("visibility") as QuestionVisibility | null) || undefined,
    handoverOnly: params.get("handoverOnly") === "true" || undefined,
    page: Number.isInteger(page) && page >= 0 ? page : 0,
    size: [20, 50, 100].includes(size) ? size : defaultPageSize,
  };
}

function syncFiltersToUrl(filters: QuestionFilters) {
  const params = new URLSearchParams();
  const current = new URLSearchParams(window.location.search);
  const importId = current.get("importId");
  if (importId) params.set("importId", importId);
  const questionId = current.get("questionId");
  if (questionId) params.set("questionId", questionId);
  const questionVersion = revisionFromUrl(current);
  if (questionId && questionVersion !== null)
    params.set("questionVersion", String(questionVersion));
  if (filters.query) params.set("q", filters.query);
  if (filters.subject) params.set("subject", filters.subject);
  if (filters.conceptId) params.set("conceptId", filters.conceptId);
  if (filters.difficulty) params.set("difficulty", filters.difficulty);
  if (filters.cognitiveLevel) params.set("cognitiveLevel", filters.cognitiveLevel);
  if (filters.lifecycle) params.set("lifecycle", filters.lifecycle);
  if (filters.quality) params.set("quality", filters.quality);
  if (filters.exposure) params.set("exposure", filters.exposure);
  if (filters.visibility) params.set("visibility", filters.visibility);
  if (filters.handoverOnly) params.set("handoverOnly", "true");
  if ((filters.page ?? 0) > 0) params.set("page", String(filters.page));
  if ((filters.size ?? defaultPageSize) !== defaultPageSize)
    params.set("size", String(filters.size));
  const search = params.toString();
  window.history.replaceState(null, "", `${window.location.pathname}${search ? `?${search}` : ""}`);
}

function revisionFromUrl(params: URLSearchParams) {
  const value = params.get("questionVersion") ?? "";
  const version = Number(value);
  return /^[1-9]\d*$/.test(value) && version <= 2147483647 ? version : null;
}

export function QuestionBank() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const canAuthor = Boolean(
    session && workspace && hasPermission(session, "CONTENT_AUTHOR", workspace.workspaceId),
  );
  const canReview = Boolean(
    session && workspace && hasPermission(session, "CONTENT_REVIEW", workspace.workspaceId),
  );
  const canPublish = Boolean(
    session && workspace && hasPermission(session, "CONTENT_PUBLISH", workspace.workspaceId),
  );
  const canManageHandover = Boolean(
    session &&
    workspace?.workspaceType === "ORGANIZATION" &&
    workspace.roles.some((role) => role === "ORG_OWNER" || role === "ORG_MANAGER") &&
    hasPermission(session, "MEMBERSHIP_MANAGE", workspace.workspaceId) &&
    hasPermission(session, "CONTENT_READ", workspace.workspaceId),
  );
  const [questionPage, setQuestionPage] = useState<QuestionPage>({
    items: [],
    page: 0,
    size: defaultPageSize,
    totalItems: 0,
    totalPages: 0,
    hasNext: false,
  });
  const [selected, setSelected] = useState<Question | null>(null);
  const deepLinkedId = useRef<string | null>(null);
  const [importBusy, setImportBusy] = useState(false);
  const [editing, setEditing] = useState<Question | "new" | null>(null);
  const [filters, setFilters] = useState<QuestionFilters>(filtersFromUrl);
  const filterWorkspace = useRef(workspace?.workspaceId);
  const requestSequence = useRef(0);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [handoverPending, setHandoverPending] = useState(false);
  const [error, setError] = useState("");

  const [editorError, setEditorError] = useState("");
  const [importOpen, setImportOpen] = useState(() =>
    new URLSearchParams(window.location.search).has("importId"),
  );
  const [conceptError, setConceptError] = useState("");
  const [notice, setNotice] = useState("");
  const [dirty, setDirty] = useState(false);
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const discardPrompt = useRef<HTMLElement>(null);
  const continueEditingButton = useRef<HTMLButtonElement>(null);
  const [editorDraft, setEditorDraft] = useState<QuestionDraft | null>(null);
  const [editorKey, setEditorKey] = useState(0);
  const [conflict, setConflict] = useState<{
    latest: Question | null;
    draft: QuestionDraft;
    base: SaveQuestionInput;
    unavailable?: boolean;
  } | null>(null);

  useEffect(() => {
    if (!confirmDiscard) return;
    const previousFocus = document.activeElement;
    discardPrompt.current?.scrollIntoView({ block: "center" });
    continueEditingButton.current?.focus();
    return () => {
      if (previousFocus instanceof HTMLElement && previousFocus.isConnected) previousFocus.focus();
    };
  }, [confirmDiscard]);

  function startEditing(question: Question | "new") {
    setEditorError("");
    setConceptError("");
    setNotice("");
    setDirty(false);
    setConfirmDiscard(false);
    setEditorDraft(null);
    setConflict(null);
    setEditorKey((key) => key + 1);
    setEditing(question);
  }

  function replaceQuestion(question: Question) {
    setSelected(question);
    setQuestionPage((page) => ({
      ...page,
      items: page.items.map((item) => (item.id === question.id ? question : item)),
    }));
  }

  function closeEditor() {
    if (saving) return;
    if (dirty) setConfirmDiscard(true);
    else setEditing(null);
  }

  function preserveUnavailableDraft(draft: QuestionDraft, base: SaveQuestionInput) {
    setConflict({ latest: null, draft, base, unavailable: true });
    setEditorError(
      "Câu hỏi đã bị xoá hoặc bạn không còn quyền. Hãy sao chép bản nháp trước khi đóng editor.",
    );
  }

  async function refreshConflict(draft: QuestionDraft, base: SaveQuestionInput) {
    if (!editing || editing === "new" || !session || !workspace) return;
    setSaving(true);
    try {
      const latest = await getQuestion(apiBaseUrl, session, workspace.workspaceId, editing.id);
      replaceQuestion(latest);
      setConflict({ latest, draft, base });
      setEditorError("");
    } catch (reason) {
      const unavailable =
        reason instanceof ApiError && (reason.status === 403 || reason.status === 404);
      if (unavailable) {
        preserveUnavailableDraft(draft, base);
      } else {
        setConflict({ latest: null, draft, base });
        setEditorError(`Không thể tải bản mới nhất. ${messageOf(reason)}`);
      }
    } finally {
      setSaving(false);
    }
  }

  const load = useCallback(
    async (nextFilters: QuestionFilters, retainDetailId?: string) => {
      if (!session || !workspace) return;
      const request = ++requestSequence.current;
      setLoading(true);
      setError("");
      try {
        const result = await searchQuestions(
          apiBaseUrl,
          session,
          workspace.workspaceId,
          nextFilters,
        );
        if (request !== requestSequence.current) return;
        setQuestionPage(result);
        setSelected(
          (current) =>
            result.items.find((item) => item.id === current?.id) ??
            (current && (current.id === deepLinkedId.current || current.id === retainDetailId)
              ? current
              : null),
        );
        syncFiltersToUrl(nextFilters);
      } catch (reason) {
        if (request === requestSequence.current) setError(messageOf(reason));
      } finally {
        if (request === requestSequence.current) setLoading(false);
      }
    },
    [session, workspace],
  );

  useEffect(() => {
    setQuestionPage((current) => ({ ...current, items: [], totalItems: 0, totalPages: 0 }));
    setSelected(null);
    setEditing(null);
    setConflict(null);
    setEditorError("");
    setNotice("");
    const initialFilters = filtersFromUrl();
    if (!canManageHandover || filterWorkspace.current !== workspace?.workspaceId)
      initialFilters.handoverOnly = undefined;
    if (initialFilters.handoverOnly) initialFilters.visibility = undefined;
    if (filterWorkspace.current !== workspace?.workspaceId) initialFilters.conceptId = undefined;
    filterWorkspace.current = workspace?.workspaceId;
    syncFiltersToUrl(initialFilters);
    setFilters(initialFilters);
    void load(initialFilters);
    return () => {
      requestSequence.current += 1;
    };
  }, [canManageHandover, load, workspace?.workspaceId]);

  useEffect(() => {
    if (!notice) return;
    const timeout = window.setTimeout(() => setNotice(""), 6000);
    return () => window.clearTimeout(timeout);
  }, [notice]);

  useEffect(() => {
    const id = new URLSearchParams(window.location.search).get("questionId");
    deepLinkedId.current = id;
    if (!id || !session || !workspace) return;
    let current = true;
    void getQuestion(apiBaseUrl, session, workspace.workspaceId, id)
      .then((q) => {
        if (current) setSelected(q);
      })
      .catch(() => {
        if (current) setError("Không thể mở câu hỏi. Bạn có thể không có quyền xem câu này.");
      });
    return () => {
      current = false;
    };
  }, [session, workspace]);

  if (!session || !workspace) return null;

  async function save(draft: QuestionDraft) {
    const { input } = draft;
    if (
      editing &&
      editing !== "new" &&
      !editing.concepts.length &&
      sameQuestionInput(input, questionInput(editing))
    ) {
      setEditing(null);
      setNotice("Không có thay đổi. Phiên bản câu hỏi được giữ nguyên.");
      return;
    }
    setSaving(true);
    setEditorError("");
    setConceptError("");
    try {
      const saved =
        editing === "new"
          ? await createQuestion(apiBaseUrl, session!, workspace!.workspaceId, input)
          : await updateQuestion(apiBaseUrl, session!, workspace!.workspaceId, editing!.id, input);
      await load({ ...filters, page: 0 });
      setSelected(saved);
      setEditing(null);
      setNotice(`Đã lưu câu hỏi v${saved.version}.`);
    } catch (reason) {
      if (
        editing &&
        editing !== "new" &&
        reason instanceof ApiError &&
        (reason.status === 403 || reason.status === 404)
      ) {
        preserveUnavailableDraft(draft, questionInput(editing));
      } else if (reason instanceof ApiError && reason.code === "QUESTION_VERSION_CONFLICT") {
        const base = questionInput(editing as Question);
        setConflict({ latest: null, draft, base });
        await refreshConflict(draft, base);
      } else if (
        reason instanceof ApiError &&
        reason.status === 422 &&
        reason.code === "QUESTION_CONCEPT_INVALID"
      ) {
        setConceptError(conceptValidationMessage(draft, reason.fieldErrors));
      } else if (
        reason instanceof ApiError &&
        reason.status === 422 &&
        reason.code === "QUESTION_METADATA_INCOMPLETE" &&
        reason.fieldErrors.some((field) => field.field === "/concepts")
      ) {
        setConceptError("Cần chọn ít nhất một khái niệm trong chương trình để lưu.");
        const otherErrors = reason.fieldErrors.filter((field) => field.field !== "/concepts");
        if (otherErrors.length) setEditorError(otherErrors.map((field) => field.message).join(" "));
      } else {
        setEditorError(messageOf(reason));
      }
    } finally {
      setSaving(false);
    }
  }

  return (
    <motion.section
      initial={importOpen ? false : { opacity: 0, y: 16 }}
      animate={{ opacity: 1, y: 0 }}
    >
      <div className="flex flex-wrap items-end justify-between gap-5">
        <div>
          <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">
            {workspace.workspaceName}
          </p>
          <h1 className="font-display mt-3 text-3xl font-bold tracking-[-.04em] sm:text-4xl md:text-6xl">
            Ngân hàng câu hỏi
          </h1>
          <p className="text-muted mt-4 max-w-2xl text-base sm:text-lg">
            Chuẩn hóa metadata để tìm lại và tái sử dụng câu hỏi đáng tin cậy khi tạo bài đánh giá.
          </p>
        </div>
        {canAuthor && (
          <div className="flex flex-wrap gap-3">
            <Button
              type="button"
              className="border-brand text-brand enabled:hover:bg-brand-soft rounded-xl border px-5 py-3 font-semibold"
              onClick={() => setImportOpen(true)}
            >
              Nhập từ Word
            </Button>
            <Button
              className="bg-brand focus-visible:ring-brand cursor-pointer rounded-xl px-5 py-3 font-semibold text-white shadow-sm transition hover:opacity-90 focus-visible:ring-2 focus-visible:ring-offset-2 active:scale-[0.98]"
              onClick={() => startEditing("new")}
              type="button"
            >
              Tạo câu hỏi
            </Button>
          </div>
        )}
      </div>

      {notice && !selected && !editing && (
        <p role="status" className="mt-4 text-emerald-700">
          {notice}
        </p>
      )}
      {error && (
        <p
          role="alert"
          className="mt-6 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700"
        >
          {error}
        </p>
      )}

      {canAuthor && importOpen && (
        <QuestionModal
          label="Nhập từ Word"
          busy={importBusy}
          onClose={() => {
            setImportOpen(false);
            const params = new URLSearchParams(window.location.search);
            params.delete("importId");
            window.history.replaceState(
              null,
              "",
              `${window.location.pathname}${params.size ? `?${params}` : ""}`,
            );
          }}
        >
          <QuestionImportReview
            key={`${workspace.workspaceId}:${session.user.id}`}
            baseUrl={apiBaseUrl}
            session={session}
            workspaceId={workspace.workspaceId}
            onBusyChange={setImportBusy}
            Editor={ImportQuestionEditor}
            onSaved={() => void load({ ...filters, page: 0 })}
          />
        </QuestionModal>
      )}

      {canManageHandover && (
        <Button
          type="button"
          aria-pressed={Boolean(filters.handoverOnly)}
          className="border-line bg-paper text-brand hover:border-brand hover:bg-brand-soft focus-visible:ring-brand aria-pressed:bg-brand-soft mt-6 inline-flex cursor-pointer items-center gap-2 rounded-xl border px-4 py-2.5 text-left text-sm font-semibold focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 active:scale-[.98]"
          onClick={() => {
            const next = {
              ...filters,
              handoverOnly: !filters.handoverOnly || undefined,
              visibility: undefined,
              page: 0,
            };
            setSelected(null);
            setNotice("");
            setQuestionPage({
              items: [],
              page: 0,
              size: next.size ?? defaultPageSize,
              totalItems: 0,
              totalPages: 0,
              hasNext: false,
            });
            setFilters(next);
            void load(next);
          }}
        >
          <HandoverIcon />
          Câu hỏi cần bàn giao
        </Button>
      )}

      <QuestionFiltersForm
        key={`${workspace.workspaceId}:${Boolean(filters.handoverOnly)}`}
        filters={filters}
        conceptLabel={
          questionPage.items
            .flatMap((item) => item.conceptMappings ?? [])
            .find((item) => item.conceptId === filters.conceptId)?.name ?? undefined
        }
        onApply={(next) => {
          setNotice("");
          const applied = {
            ...next,
            handoverOnly: filters.handoverOnly,
            page: 0,
            size: filters.size ?? defaultPageSize,
          };
          setFilters(applied);
          void load(applied);
        }}
      />

      <div className="mt-6">
        <QuestionList
          conceptFiltered={Boolean(filters.conceptId)}
          handoverOnly={Boolean(filters.handoverOnly)}
          unavailable={Boolean(error)}
          loading={loading}
          questionPage={questionPage}
          selectedId={selected?.id}
          onSelect={(question) => {
            setNotice("");
            setSelected((current) => (current?.id === question.id ? null : question));
            setEditing(null);
          }}
          onPageChange={(page) => {
            const next = { ...filters, page };
            setFilters(next);
            setSelected(null);
            void load(next);
          }}
          onPageSizeChange={(size) => {
            const next = { ...filters, page: 0, size };
            setFilters(next);
            setSelected(null);
            void load(next);
          }}
        />
      </div>
      {editing ? (
        <QuestionModal
          label={editing === "new" ? "Tạo câu hỏi" : "Chỉnh sửa câu hỏi"}
          onClose={closeEditor}
        >
          {confirmDiscard && (
            <section
              ref={discardPrompt}
              role="alertdialog"
              aria-label="Bỏ thay đổi chưa lưu?"
              onKeyDown={(event) => {
                if (event.key === "Escape") {
                  event.stopPropagation();
                  setConfirmDiscard(false);
                }
              }}
              className="m-5 rounded-xl border p-4"
            >
              <p>Bỏ thay đổi chưa lưu?</p>
              <button
                type="button"
                className="m-2 rounded-lg border px-3 py-2"
                onClick={() => {
                  setEditing(null);
                  setConfirmDiscard(false);
                  setDirty(false);
                }}
              >
                Bỏ thay đổi
              </button>
              <button
                type="button"
                className="m-2 rounded-lg border px-3 py-2"
                ref={continueEditingButton}
                onClick={() => setConfirmDiscard(false)}
              >
                Tiếp tục sửa
              </button>
            </section>
          )}
          <QuestionEditor
            key={editorKey}
            draft={editorDraft}
            onDirtyChange={setDirty}
            error={editorError}
            conceptError={conceptError}
            blocked={Boolean(conflict)}
            locked={confirmDiscard}
            conflict={
              conflict && (
                <div role="alert" className="mt-4 space-y-3 rounded-xl border p-4">
                  <p>
                    {conflict.latest
                      ? `Câu hỏi đã được cập nhật ở nơi khác (v${conflict.latest.version}). Bản đang sửa được giữ nguyên.`
                      : conflict.unavailable
                        ? "Bản nháp vẫn được giữ ở đây để bạn sao chép."
                        : "Câu hỏi đã được cập nhật ở nơi khác. Hãy tải bản mới nhất trước khi lưu tiếp."}
                  </p>
                  {conflict.latest ? (
                    <>
                      <button
                        type="button"
                        className="text-brand underline"
                        onClick={() => {
                          setEditing(conflict.latest);
                          setEditorDraft(null);
                          setConflict(null);
                          setEditorKey((key) => key + 1);
                        }}
                      >
                        Tải bản mới nhất (bỏ phần đang sửa)
                      </button>
                      <details>
                        <summary className="text-brand cursor-pointer">
                          Xem khác biệt rồi sửa lại
                        </summary>
                        <p className="mt-2 text-sm">
                          Mục bạn chưa sửa sẽ giữ bản mới nhất. Với mục cả hai cùng sửa, áp dụng bản
                          nháp sẽ giữ phần bạn sửa. Loại câu hỏi và đáp án được xử lý cùng nhau.
                        </p>
                        <QuestionChanges
                          base={conflict.base}
                          draft={conflict.draft.input}
                          baseConcepts={editing !== "new" ? (editing.conceptMappings ?? []) : []}
                          draftConcepts={conflict.draft.concepts}
                          latest={conflict.latest}
                        />
                        <button
                          type="button"
                          className="text-brand underline"
                          onClick={() => {
                            setEditorDraft({
                              input: mergeQuestionInput(
                                conflict.base,
                                conflict.draft.input,
                                questionInput(conflict.latest!),
                              ),
                              concepts: questionFieldChanged(
                                conflict.base,
                                conflict.draft.input,
                                "conceptSelection",
                              )
                                ? conflict.draft.concepts
                                : (conflict.latest!.conceptMappings ?? []),
                            });
                            setEditing(conflict.latest);
                            setConflict(null);
                            setEditorKey((key) => key + 1);
                          }}
                        >
                          Áp dụng bản nháp lên v{conflict.latest.version}
                        </button>
                      </details>
                    </>
                  ) : conflict.unavailable ? (
                    <>
                      <label className="block">
                        Bản nháp để sao chép
                        <textarea
                          aria-label="Bản nháp để sao chép"
                          className="mt-2 min-h-48 w-full rounded-lg border p-3"
                          readOnly
                          value={draftText(conflict.draft.input, conflict.draft.concepts)}
                          onFocus={(event) => event.currentTarget.select()}
                        />
                      </label>
                      <button
                        type="button"
                        className="text-brand underline"
                        onClick={async () => {
                          setEditing(null);
                          setSelected(null);
                          setDirty(false);
                          setConflict(null);
                          setConfirmDiscard(false);
                          await load(filters);
                        }}
                      >
                        Đóng editor và tải lại danh sách (bỏ bản nháp)
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      disabled={saving}
                      onClick={() => void refreshConflict(conflict.draft, conflict.base)}
                    >
                      Thử tải lại bản mới nhất
                    </button>
                  )}
                </div>
              )
            }
            initial={editing === "new" ? null : editing}
            saving={saving}
            onCancel={closeEditor}
            onSave={save}
          />
        </QuestionModal>
      ) : selected ? (
        <QuestionModal
          label="Chi tiết câu hỏi"
          busy={handoverPending}
          onClose={() => {
            deepLinkedId.current = null;
            const params = new URLSearchParams(window.location.search);
            params.delete("questionId");
            params.delete("questionVersion");
            window.history.replaceState(
              null,
              "",
              `${window.location.pathname}${params.size ? `?${params}` : ""}`,
            );
            setSelected(null);
            setNotice("");
          }}
        >
          {notice && (
            <p
              role="status"
              className="bg-paper sticky top-16 z-20 m-5 rounded-xl border p-4 text-emerald-700 shadow-sm"
            >
              {notice}
            </p>
          )}
          <QuestionDetail
            key={`${workspace.workspaceId}:${selected.id}:${selected.version}`}
            question={selected}
            initialVersion={
              selected.id === deepLinkedId.current
                ? revisionFromUrl(new URLSearchParams(window.location.search))
                : null
            }
            canAuthor={canAuthor}
            canReview={canReview}
            canPublish={canPublish}
            canManageHandover={canManageHandover}
            handoverPending={handoverPending}
            onHandoverPendingChange={setHandoverPending}
            onHandoverChanged={(question, action) => {
              replaceQuestion(question);
              if (action)
                setNotice(
                  action === "transfer"
                    ? "Đã bàn giao quyền sửa câu hỏi."
                    : "Đã lưu trữ câu hỏi thay tác giả.",
                );
              void load(filters, question.id);
            }}
            onChanged={async (question) => {
              await load(filters);
              setSelected(question);
              setNotice(`Đã chuyển sang ${lifecycleNames[question.lifecycle]}.`);
            }}
            onEdit={() => startEditing(selected)}
            onArchived={async (question) => {
              replaceQuestion(question);
              setNotice("Đã lưu trữ câu hỏi.");
            }}
            onDeleted={async () => {
              setSelected(null);
              setNotice("Đã xoá câu hỏi.");
              const next = { ...filters, page: 0 };
              setFilters(next);
              await load(next);
            }}
          />
        </QuestionModal>
      ) : null}
    </motion.section>
  );
}

function QuestionFiltersForm({
  filters,
  conceptLabel,
  onApply,
}: {
  filters: QuestionFilters;
  conceptLabel?: string;
  onApply: (filters: QuestionFilters) => void;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    onApply({
      query: String(form.get("query") ?? "").trim() || undefined,
      subject: String(form.get("subject") ?? "").trim() || undefined,
      conceptId: filters.conceptId,
      difficulty: (String(form.get("difficulty") ?? "") || undefined) as
        EmpiricalDifficulty | undefined,
      cognitiveLevel: (String(form.get("cognitiveLevel") ?? "") || undefined) as
        CognitiveLevel | undefined,
      lifecycle: (String(form.get("lifecycle") ?? "") || undefined) as
        QuestionLifecycle | undefined,
      quality: (String(form.get("quality") ?? "") || undefined) as QuestionQuality | undefined,
      exposure: (String(form.get("exposure") ?? "") || undefined) as QuestionExposure | undefined,
      visibility: (String(form.get("visibility") ?? "") || undefined) as
        QuestionVisibility | undefined,
    });
  }
  const hasAdvancedFilters = Boolean(
    filters.subject ||
    filters.conceptId ||
    filters.difficulty ||
    filters.cognitiveLevel ||
    filters.lifecycle ||
    filters.quality ||
    filters.exposure ||
    filters.visibility,
  );
  return (
    <SearchFilterForm
      label="Tìm câu hỏi"
      queryName="query"
      queryLabel="Tìm câu hỏi"
      queryPlaceholder="Tìm theo nội dung hoặc nguồn"
      defaultQuery={filters.query}
      hasAdvancedFilters={hasAdvancedFilters}
      onSubmit={submit}
      onClear={() => onApply({})}
      className="mt-9"
      filtersClassName="sm:grid-cols-2 xl:grid-cols-3"
    >
      <input
        aria-label="Môn học"
        className="border-line focus:border-brand min-w-0 rounded-xl border bg-transparent px-4 py-3 outline-none"
        defaultValue={filters.subject}
        name="subject"
        placeholder="Môn học, ví dụ: Toán"
      />
      <ConceptFilter
        session={session}
        tenantId={workspace.workspaceId}
        value={filters.conceptId}
        label={conceptLabel}
        onChange={(conceptId) => onApply({ ...filters, conceptId })}
      />
      <FilterSelect defaultValue={filters.difficulty} name="difficulty" label="Độ khó">
        {Object.entries(difficultyNames).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </FilterSelect>
      <FilterSelect
        defaultValue={filters.cognitiveLevel}
        name="cognitiveLevel"
        label="Mức độ nhận thức"
      >
        {Object.entries(cognitiveNames).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </FilterSelect>
      <FilterSelect defaultValue={filters.lifecycle} name="lifecycle" label="Trạng thái">
        {Object.entries(lifecycleNames).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </FilterSelect>
      <FilterSelect defaultValue={filters.quality} name="quality" label="Chất lượng">
        {Object.entries(qualityNames).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </FilterSelect>
      <FilterSelect defaultValue={filters.exposure} name="exposure" label="Mức sử dụng">
        {Object.entries(exposureNames).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </FilterSelect>
      {!filters.handoverOnly && (
        <FilterSelect defaultValue={filters.visibility} name="visibility" label="Phạm vi sở hữu">
          {userManagedVisibilities.map((value) => (
            <option key={value} value={value}>
              {visibilityNames[value]}
            </option>
          ))}
        </FilterSelect>
      )}
    </SearchFilterForm>
  );
}

function FilterSelect({
  defaultValue,
  name,
  label,
  children,
}: {
  defaultValue?: string;
  name: string;
  label: string;
  children: ReactNode;
}) {
  return (
    <label className="grid min-w-0 gap-1.5">
      <span className="text-sm font-medium">{label}</span>
      <select
        className="border-line focus-visible:ring-brand hover:border-brand/40 w-full min-w-0 cursor-pointer rounded-xl border bg-transparent px-4 py-3 focus-visible:ring-2"
        defaultValue={defaultValue ?? ""}
        name={name}
      >
        <option value="">Tất cả</option>
        {children}
      </select>
    </label>
  );
}

function QuestionList({
  conceptFiltered,
  handoverOnly,
  unavailable,
  loading,
  questionPage,
  selectedId,
  onSelect,
  onPageChange,
  onPageSizeChange,
}: {
  conceptFiltered: boolean;
  handoverOnly: boolean;
  unavailable: boolean;
  loading: boolean;
  questionPage: QuestionPage;
  selectedId?: string;
  onSelect: (question: Question) => void;
  onPageChange: (page: number) => void;
  onPageSizeChange: (size: number) => void;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  return (
    <section className="border-line bg-paper min-w-0 rounded-2xl border p-5 shadow-sm">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-2">
          <h2 className="text-xl font-bold">{handoverOnly ? "Danh sách bàn giao" : "Câu hỏi"}</h2>
          <InfoTooltip text="Chọn một câu hỏi để xem đầy đủ nội dung, đáp án và metadata." />
        </div>
        {(!handoverOnly || !unavailable) && (
          <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-sm font-bold">
            {questionPage.totalItems}
          </span>
        )}
      </div>
      {loading ? (
        <p className="text-muted py-12 text-center">Đang tải câu hỏi…</p>
      ) : unavailable && handoverOnly ? (
        <p className="text-muted py-12 text-center">Danh sách bàn giao hiện không khả dụng.</p>
      ) : questionPage.items.length === 0 ? (
        <p className="text-muted mt-5 rounded-xl bg-slate-50 p-6 text-center text-sm">
          {handoverOnly
            ? "Chưa có câu hỏi dùng chung cần bàn giao với bộ lọc hiện tại."
            : conceptFiltered
              ? "Không có câu hỏi thuộc khái niệm đã chọn. Bạn có thể bỏ lọc khái niệm ở trên."
              : "Chưa có câu hỏi phù hợp với bộ lọc."}
        </p>
      ) : (
        <div className="mt-5 grid gap-3 md:grid-cols-2">
          {questionPage.items.map((question) => (
            <button
              aria-pressed={selectedId === question.id}
              className={`focus-visible:ring-brand min-w-0 cursor-pointer rounded-xl border p-5 text-left transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 active:scale-[.99] ${selectedId === question.id ? "border-brand bg-brand-soft" : "border-line hover:border-brand/40"}`}
              key={question.id}
              onClick={() => onSelect(question)}
              type="button"
            >
              <div className="flex flex-wrap items-center gap-2">
                <Badge>{visibilityNames[question.visibility]}</Badge>
                <Badge>{difficultyNames[question.statistics.difficulty]}</Badge>
                <CognitiveBadge level={question.cognitiveLevel} />
                <span className="text-muted ml-auto text-xs">
                  {formatDuration(question.expectedTimeSeconds)}
                </span>
              </div>
              <p className="text-brand mt-3 text-xs font-bold uppercase tracking-wide">
                {question.subject} · {lifecycleNames[question.lifecycle]}
              </p>
              <div className="question-content question-card-content mt-3 font-semibold leading-6">
                <QuestionContent
                  session={session}
                  value={question.content}
                  workspaceId={workspace.workspaceId}
                />
              </div>
              <p className="text-muted mt-3 truncate text-xs">
                <QuestionConcepts question={question} compact />
              </p>
            </button>
          ))}
        </div>
      )}
      {!loading && (!handoverOnly || !unavailable) && questionPage.totalItems > 0 && (
        <div className="border-line mt-5 flex flex-wrap items-center justify-between gap-3 border-t pt-4">
          <p className="text-muted text-sm">
            {questionPage.page * questionPage.size + 1}–
            {Math.min((questionPage.page + 1) * questionPage.size, questionPage.totalItems)} /{" "}
            {questionPage.totalItems} câu hỏi
          </p>
          <div className="flex flex-wrap items-center gap-2">
            <label className="text-muted flex items-center gap-2 text-sm">
              Mỗi trang
              <select
                aria-label="Số câu hỏi mỗi trang"
                className="border-line rounded-lg border bg-transparent px-2 py-2"
                onChange={(event) => onPageSizeChange(Number(event.currentTarget.value))}
                value={questionPage.size}
              >
                {[20, 50, 100].map((size) => (
                  <option key={size} value={size}>
                    {size}
                  </option>
                ))}
              </select>
            </label>
            <button
              className="border-line disabled:text-muted cursor-pointer rounded-lg border px-3 py-2 text-sm font-semibold disabled:cursor-not-allowed"
              disabled={questionPage.page === 0}
              onClick={() => onPageChange(questionPage.page - 1)}
              type="button"
            >
              Trước
            </button>
            <span className="text-sm font-semibold">
              {questionPage.page + 1}/{Math.max(questionPage.totalPages, 1)}
            </span>
            <button
              className="border-line disabled:text-muted cursor-pointer rounded-lg border px-3 py-2 text-sm font-semibold disabled:cursor-not-allowed"
              disabled={!questionPage.hasNext}
              onClick={() => onPageChange(questionPage.page + 1)}
              type="button"
            >
              Sau
            </button>
          </div>
        </div>
      )}
    </section>
  );
}

function QuestionDetail({
  question,
  initialVersion,
  canAuthor,
  canReview,
  canPublish,
  canManageHandover,
  handoverPending,
  onHandoverPendingChange,
  onHandoverChanged,
  onChanged,
  onEdit,
  onDeleted,
  onArchived,
}: {
  question: Question;
  initialVersion: number | null;
  canAuthor: boolean;
  canReview: boolean;
  canPublish: boolean;
  canManageHandover: boolean;
  handoverPending: boolean;
  onHandoverPendingChange: (pending: boolean) => void;
  onHandoverChanged: (question: Question, action?: HandoverAction) => void;
  onChanged: (question: Question) => Promise<void>;
  onEdit: () => void;
  onDeleted: () => Promise<void>;
  onArchived: (question: Question) => Promise<void>;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  const [pendingTarget, setPendingTarget] = useState<QuestionLifecycle | null>(null);
  const transitionPending = pendingTarget !== null;
  const [transitionError, setTransitionError] = useState("");
  const [transitionFields, setTransitionFields] = useState<string[]>([]);
  const eligible =
    canManageHandover && question.visibility === "ORGANIZATION" && question.handoverEligible;
  const transitions = availableTransitions(question, {
    userId: session.user.id,
    canAuthor,
    canReview,
    canPublish,
  }).filter(({ target }) => !(eligible && target === "ARCHIVED"));
  async function transition(targetLifecycle: QuestionLifecycle) {
    setPendingTarget(targetLifecycle);
    setTransitionError("");
    setTransitionFields([]);
    try {
      const saved = await transitionQuestionLifecycle(
        apiBaseUrl,
        session,
        workspace.workspaceId,
        question.id,
        { targetLifecycle, expectedVersion: question.version },
      );
      await onChanged(saved);
    } catch (reason) {
      setTransitionError(reason instanceof ApiError ? reason.message : messageOf(reason));
      if (reason instanceof ApiError && reason.code === "QUESTION_METADATA_INCOMPLETE")
        setTransitionFields(reason.fieldErrors.map((field) => field.message));
    } finally {
      setPendingTarget(null);
    }
  }
  const [revisionSelection, selectRevision] = useState(() =>
    initialVersion === null ? null : { version: initialVersion, fromLink: true },
  );
  const [audit, setAudit] = useState<QuestionAuditEntry[]>([]);
  const [auditError, setAuditError] = useState("");
  const [auditLoading, setAuditLoading] = useState(true);
  useEffect(() => {
    let active = true;
    setAuditLoading(true);
    void getQuestionAudit(apiBaseUrl, session, workspace.workspaceId, question.id)
      .then((items) => {
        if (active) {
          setAudit(items);
          setAuditError("");
          setAuditLoading(false);
        }
      })
      .catch(() => {
        if (active) {
          setAudit([]);
          setAuditError("Không thể tải lịch sử phiên bản.");
          setAuditLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [question.id, question.version, session, workspace.workspaceId]);
  const viewingVersion = revisionSelection?.version ?? null;
  const hasRevision = audit.some((entry) => entry.version === viewingVersion);
  const revisionRequest = useMemo(
    () =>
      revisionSelection && hasRevision
        ? {
            version: revisionSelection.version,
            session,
            workspaceId: workspace.workspaceId,
            questionId: question.id,
          }
        : null,
    [revisionSelection, hasRevision, session, workspace.workspaceId, question.id],
  );
  const [revisionResult, setRevisionResult] = useState<{
    request: NonNullable<typeof revisionRequest>;
    revision?: QuestionRevision;
    error?: string;
  }>();
  const result = revisionResult?.request === revisionRequest ? revisionResult : undefined;
  const revision = result?.revision;
  const revisionLoading = revisionRequest !== null && !result;
  useEffect(() => {
    if (!revisionRequest) return;
    const controller = new AbortController();
    void getQuestionRevision(
      apiBaseUrl,
      revisionRequest.session,
      revisionRequest.workspaceId,
      revisionRequest.questionId,
      revisionRequest.version,
      controller.signal,
    ).then(
      (revision) => {
        if (!controller.signal.aborted) setRevisionResult({ request: revisionRequest, revision });
      },
      (reason: unknown) => {
        if (controller.signal.aborted) return;
        const status = reason instanceof ApiError ? reason.status : null;
        const error =
          status === 404
            ? "Phiên bản này không khả dụng với bạn."
            : status === 0
              ? "Không thể kết nối, vui lòng thử lại."
              : messageOf(reason);
        setRevisionResult({ request: revisionRequest, error });
      },
    );
    return () => controller.abort();
  }, [revisionRequest]);
  return (
    <motion.aside
      key={question.id}
      className="p-5 sm:p-7"
      initial={{ opacity: 0, x: 12 }}
      animate={{ opacity: 1, x: 0 }}
    >
      <div className="flex items-start justify-between gap-4">
        <div>
          <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">Chi tiết</p>
          <h2 className="mt-2 text-2xl font-bold">Metadata câu hỏi</h2>
        </div>
        {canAuthor && question.authorId === session.user.id && canEditQuestion(question) && (
          <button
            className="border-line hover:border-brand hover:text-brand cursor-pointer rounded-xl border px-4 py-2 text-sm font-semibold transition"
            onClick={onEdit}
            type="button"
          >
            Chỉnh sửa
          </button>
        )}
      </div>
      {transitions.length > 0 && (
        <div className="mt-4 flex flex-wrap gap-2" aria-busy={transitionPending}>
          {transitions.map(({ target, label }) => {
            const primary = target === "READY" || target === "APPROVED";
            return (
              <button
                key={target}
                type="button"
                disabled={transitionPending || handoverPending}
                className={`focus-visible:ring-brand cursor-pointer rounded-xl border px-4 py-2 text-sm font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 enabled:active:scale-[.98] disabled:cursor-not-allowed disabled:opacity-50 ${primary ? "bg-brand border-brand text-white enabled:hover:brightness-110" : "border-line enabled:hover:border-brand enabled:hover:text-brand"}`}
                onClick={() => void transition(target)}
              >
                {pendingTarget === target ? "Đang chuyển…" : label}
              </button>
            );
          })}
        </div>
      )}
      {transitionError && (
        <div role="alert" className="mt-3 text-sm text-red-700">
          <p>{transitionError}</p>
          {transitionFields.length > 0 && (
            <ul>
              {transitionFields.map((message) => (
                <li key={message}>{message}</li>
              ))}
            </ul>
          )}
        </div>
      )}
      {eligible && (
        <QuestionHandoverActions
          key={`${question.id}:${question.version}`}
          baseUrl={apiBaseUrl}
          session={session}
          workspaceId={workspace.workspaceId}
          question={question}
          canArchive={canReview && question.lifecycle === "APPROVED"}
          disabled={transitionPending}
          onPendingChange={onHandoverPendingChange}
          onChanged={onHandoverChanged}
        />
      )}
      <div className="question-content mt-7 text-lg leading-8">
        <QuestionContent
          session={session}
          value={question.content}
          workspaceId={workspace.workspaceId}
        />
      </div>
      <QuestionUsageStatisticsPanel
        key={`${workspace.workspaceId}:${question.id}:${question.version}`}
        baseUrl={apiBaseUrl}
        session={session}
        workspaceId={workspace.workspaceId}
        questionId={question.id}
        version={question.version}
      />
      <dl className="mt-7 grid gap-4 sm:grid-cols-2">
        <Metadata label="Môn học" value={question.subject} />
        <Metadata label="Trạng thái" value={lifecycleNames[question.lifecycle]} />
        <Metadata
          label="Loại câu hỏi"
          value={question.type ? typeNames[question.type] : "Chưa phân loại"}
          wide
        />
        <AnswerConfiguration question={question} />
        <Metadata
          label="Độ khó thực nghiệm"
          value={difficultyNames[question.statistics.difficulty]}
        />
        <Metadata label="Cỡ mẫu" value={`${question.statistics.sampleSize} lượt làm hợp lệ`} />
        <Metadata label="Chất lượng" value={qualityNames[question.quality]} />
        <Metadata
          label="Dữ liệu chấm điểm"
          value={question.exposure === "USED" ? "Có lượt làm hợp lệ" : "Chưa có lượt làm hợp lệ"}
        />
        {question.statistics.correctRate !== null && (
          <Metadata
            label="Tỷ lệ trả lời đúng"
            value={`${Math.round(question.statistics.correctRate * 100)}%`}
          />
        )}
        <Metadata label="Thời gian dự kiến" value={formatDuration(question.expectedTimeSeconds)} />
        <Metadata label="Mức độ nhận thức" value={cognitiveNames[question.cognitiveLevel]} />
        <Metadata label="Tác giả" value={question.authorEmail} wide />
        <Metadata label="Phạm vi sở hữu" value={visibilityNames[question.visibility]} />
        <Metadata label="Phiên bản" value={`v${question.version}`} />
        <Metadata label="Nguồn" value={question.source || "Không khai báo"} wide />
        <Metadata label="Tài liệu gốc" value={question.sourceDocument || "Không khai báo"} wide />
        <Metadata label="Phiên bản nguồn" value={question.sourceVersion || "Không khai báo"} />
        <Metadata label="Đề thi nguồn" value={question.sourceExam || "Không khai báo"} wide />
        <Metadata label="Lô nhập" value={question.importBatch || "Không khai báo"} />
        <Metadata
          label="Trang"
          value={question.sourcePage ? String(question.sourcePage) : "Không khai báo"}
        />
        <Metadata label="Khái niệm" value={<QuestionConcepts question={question} />} wide />
      </dl>
      <p className="text-muted mt-5 text-sm" role="status">
        {auditLoading
          ? "Đang tải lịch sử…"
          : auditError || (audit.length === 0 ? "Chưa có lịch sử." : "")}
      </p>
      {revisionSelection?.fromLink && !auditLoading && !auditError && !hasRevision && (
        <p role="alert" className="text-muted mt-3 text-sm">
          Phiên bản này không khả dụng với bạn.
        </p>
      )}
      {audit.length > 0 && (
        <section className="border-line mt-7 border-t pt-5">
          <h3 className="font-bold">Lịch sử phiên bản</h3>
          <ol className="mt-3 space-y-2 text-sm">
            {audit.map((entry) => (
              <li className="border-line rounded-lg border p-3" key={entry.version}>
                <button
                  type="button"
                  aria-pressed={viewingVersion === entry.version}
                  disabled={revisionLoading}
                  className="text-brand focus-visible:ring-brand cursor-pointer rounded underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 enabled:hover:decoration-2 enabled:active:scale-[.98] disabled:cursor-not-allowed disabled:opacity-60"
                  onClick={() =>
                    selectRevision(
                      viewingVersion === entry.version && revision
                        ? null
                        : { version: entry.version, fromLink: false },
                    )
                  }
                >
                  Xem v{entry.version}
                </button>{" "}
                ·{" "}
                {entry.action === "OWNERSHIP_TRANSFERRED"
                  ? "Bàn giao quyền sửa"
                  : entry.action === "TRANSITIONED"
                    ? entry.authorMembershipState
                      ? "Lưu trữ thay tác giả"
                      : `Chuyển trạng thái: ${entry.fromLifecycle ? lifecycleNames[entry.fromLifecycle] : ""} → ${entry.toLifecycle ? lifecycleNames[entry.toLifecycle] : ""}`
                    : entry.action === "CREATED"
                      ? "Tạo"
                      : "Cập nhật"}{" "}
                · {visibilityNames[entry.visibility]}
                <div className="text-muted mt-1">
                  {new Date(entry.occurredAt).toLocaleString("vi-VN", {
                    timeZone: "Asia/Ho_Chi_Minh",
                  })}
                  {` · ${entry.actorId === session.user.id && entry.authorMembershipState ? "Bạn" : entry.actorId === question.authorId ? question.authorEmail : "Thành viên khác"}`}
                </div>
                {entry.reason && (
                  <p className="text-muted mt-1 break-words">Lý do: {entry.reason}</p>
                )}
                <div className="text-muted mt-1">
                  {entry.sourceDocument || "Không có tài liệu"}
                  {entry.source ? ` · ${entry.source}` : ""}
                  {entry.sourceExam ? ` · ${entry.sourceExam}` : ""}
                  {entry.sourcePage ? ` · trang ${entry.sourcePage}` : ""}
                  {entry.importBatch ? ` · lô ${entry.importBatch}` : ""}
                </div>
                {viewingVersion === entry.version && (
                  <div className="mt-4 space-y-2">
                    <p role="status">{revisionLoading ? "Đang tải phiên bản…" : result?.error}</p>
                    {revision && revision.id === question.id && (
                      <section aria-label={`Nội dung phiên bản v${revision.version}`}>
                        <h4 className="font-bold">Đang xem v{revision.version}</h4>
                        <p>
                          {revision.type ? typeNames[revision.type] : "Chưa phân loại"} ·{" "}
                          {lifecycleNames[revision.lifecycle]} ·{" "}
                          {new Date(revision.updatedAt).toLocaleString("vi-VN", {
                            timeZone: "Asia/Ho_Chi_Minh",
                          })}
                        </p>
                        <QuestionContent
                          value={revision.content}
                          session={session}
                          workspaceId={workspace.workspaceId}
                        />
                        <dl>
                          <AnswerConfiguration question={revision} />
                        </dl>
                        {revision.version !== question.version && (
                          <QuestionUsageStatisticsPanel
                            baseUrl={apiBaseUrl}
                            session={session}
                            workspaceId={workspace.workspaceId}
                            questionId={question.id}
                            version={revision.version}
                            history
                            focusOnOpen={revisionSelection?.fromLink}
                          />
                        )}
                      </section>
                    )}
                  </div>
                )}
              </li>
            ))}
          </ol>
        </section>
      )}
      {canAuthor && question.authorId === session.user.id && canEditQuestion(question) && (
        <QuestionDeleteAction
          key={question.id}
          baseUrl={apiBaseUrl}
          session={session}
          workspaceId={workspace.workspaceId}
          question={question}
          onDeleted={onDeleted}
          onArchived={onArchived}
        />
      )}
    </motion.aside>
  );
}

function ImportQuestionEditor({ onSave, ...props }: ImportEditorProps) {
  return <QuestionEditor {...props} onSave={(draft) => onSave(draft.input)} />;
}

function QuestionEditor({
  initial,
  draft,
  onDirtyChange,
  saving,
  error,
  conceptError,
  blocked,
  locked,
  conflict,
  onCancel,
  onSave,
  importReview = false,
  lockedConcepts,
  saveDisabled = false,
  saveHint,
  onInputChange,
}: {
  initial: Question | SaveQuestionInput | null;
  draft?: QuestionDraft | null;
  onDirtyChange?: (dirty: boolean) => void;
  importReview?: boolean;
  lockedConcepts?: ImportEditorProps["lockedConcepts"];
  saveDisabled?: boolean;
  saveHint?: ReactNode;
  onInputChange?: (input: SaveQuestionInput) => void;
  saving: boolean;
  error?: string;
  conceptError?: string;
  blocked?: boolean;
  locked?: boolean;
  conflict?: ReactNode;
  onCancel: () => void;
  onSave: (draft: QuestionDraft) => Promise<void>;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  const stored = initial && "version" in initial ? initial : null;
  const imported = initial && !("version" in initial) ? initial : null;
  const initialVersion = stored?.version;
  const [draftInitial] = useState(draft?.input ?? (stored ? questionInput(stored) : imported));
  const [concepts, setConcepts] = useState<SelectedConcept[]>(
    draft?.concepts ?? stored?.conceptMappings ?? [],
  );
  const [primaryConceptId, setPrimaryConceptId] = useState(draftInitial?.primaryConceptId ?? null);
  const [content, setContent] = useState(draftInitial?.content ?? "");
  const [type, setType] = useState<QuestionType>(draftInitial?.type ?? "MULTIPLE_CHOICE");
  const [answerItems, setAnswerItems] = useState<AnswerItem[]>(
    draftInitial?.answerItems?.length
      ? draftInitial.answerItems
      : (["A", "B", "C", "D"] as const).map((itemKey, index) => ({
          itemKey,
          content: "",
          correct: !importReview && index === 0,
        })),
  );
  const [shortAnswer, setShortAnswer] = useState(draftInitial?.shortAnswer ?? "");
  const [gradingGuide, setGradingGuide] = useState(draftInitial?.gradingGuide ?? "");
  const [previewing, setPreviewing] = useState(false);
  const feedback = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (error || blocked) {
      feedback.current?.scrollIntoView({ block: "center" });
      feedback.current?.focus({ preventScroll: true });
    }
  }, [error, blocked]);

  const formRef = useRef<HTMLFormElement>(null);
  const baseline = useRef<SaveQuestionInput | null>(stored ? questionInput(stored) : imported);
  const [formChanges, setFormChanges] = useState(0);
  const hasLockedConcepts = Boolean(lockedConcepts?.length);
  const readInput = useCallback(
    (element: HTMLFormElement): SaveQuestionInput => {
      const form = new FormData(element);
      return {
        content,
        type,
        answerItems: type === "MULTIPLE_CHOICE" || type === "TRUE_FALSE" ? answerItems : [],
        shortAnswer: type === "SHORT_ANSWER" ? shortAnswer : null,
        shortAnswerMaxLength: type === "SHORT_ANSWER" ? 4 : null,
        gradingGuide: type === "ESSAY" ? gradingGuide : null,
        subject: String(form.get("subject") ?? ""),
        expectedTimeSeconds: Number(form.get("expectedTimeSeconds")),
        cognitiveLevel: String(form.get("cognitiveLevel")) as CognitiveLevel,
        visibility: (importReview
          ? "PRIVATE"
          : String(form.get("visibility"))) as QuestionVisibility,
        source: String(form.get("source") ?? ""),
        sourceDocument: String(form.get("sourceDocument") ?? ""),
        sourceVersion: String(form.get("sourceVersion") ?? ""),
        sourceExam: String(form.get("sourceExam") ?? ""),
        importBatch: String(form.get("importBatch") ?? ""),
        sourcePage: form.get("sourcePage") ? Number(form.get("sourcePage")) : null,
        expectedVersion: initialVersion,
        // Verification reads confirmed concept IDs from the stored candidate.
        ...(importReview
          ? {
              concepts: hasLockedConcepts
                ? []
                : String(form.get("concepts") ?? "")
                    .split(",")
                    .map((value) => value.trim())
                    .filter(Boolean),
            }
          : {
              concepts: [],
              conceptIds: concepts.map((item) => item.conceptId),
              primaryConceptId,
            }),
      };
    },
    [
      content,
      type,
      answerItems,
      shortAnswer,
      gradingGuide,
      initialVersion,
      importReview,
      hasLockedConcepts,
      concepts,
      primaryConceptId,
    ],
  );
  useEffect(() => {
    if (!formRef.current || blocked || saving || locked) return;
    const input = readInput(formRef.current);
    baseline.current ??= input;
    onDirtyChange?.(!sameQuestionInput(input, baseline.current));
    onInputChange?.(input);
  }, [readInput, formChanges, onDirtyChange, onInputChange, blocked, saving, locked]);
  function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    void onSave({ input: readInput(event.currentTarget), concepts });
  }
  return (
    <motion.form
      ref={formRef}
      onChange={() => setFormChanges((count) => count + 1)}
      className="p-5 sm:p-7"
      initial={{ opacity: 0, x: 12 }}
      animate={{ opacity: 1, x: 0 }}
      onSubmit={submit}
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">
            {importReview ? "Duyệt câu hỏi" : "Editor"}
          </p>
          <h2 className="mt-2 text-2xl font-bold">
            {importReview ? "Chỉnh sửa câu hỏi" : initial ? "Chỉnh sửa metadata" : "Câu hỏi mới"}
          </h2>
        </div>
        {type !== "ESSAY" && (
          <Button
            className="border-brand text-brand hover:bg-brand-soft cursor-pointer rounded-xl border px-4 py-2 text-sm font-semibold transition"
            onClick={() => setPreviewing((current) => !current)}
            type="button"
          >
            {previewing ? "Ẩn xem trước" : "Xem trước như học sinh"}
          </Button>
        )}
      </div>
      {initial && "version" in initial && (
        <p className="text-muted mt-3 text-sm">
          Lưu sẽ tạo v{initial.version + 1}. Đề đã phát hành vẫn dùng phiên bản cũ.
        </p>
      )}
      <div ref={feedback} tabIndex={-1}>
        {error && (
          <p role="alert" className="mt-4 text-red-700">
            {error}
          </p>
        )}
        {conflict}
      </div>
      <fieldset disabled={blocked || saving || locked}>
        {previewing && type !== "ESSAY" && (
          <QuestionTypePreview
            draft={{
              content,
              type,
              answerItems,
              shortAnswerMaxLength: type === "SHORT_ANSWER" ? 4 : null,
            }}
            session={session}
            workspaceId={workspace.workspaceId}
          />
        )}
        <Field label="Nội dung câu hỏi" required>
          <QuestionContentEditor
            onChange={setContent}
            session={session}
            value={content}
            workspaceId={workspace.workspaceId}
          />
        </Field>
        <Field label="Loại câu hỏi" required>
          <select
            className="border-line focus:border-brand mt-2 w-full cursor-pointer rounded-xl border bg-transparent px-4 py-3 outline-none"
            onChange={(event) => setType(event.target.value as QuestionType)}
            value={type}
          >
            {Object.entries(typeNames).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </Field>
        {(type === "MULTIPLE_CHOICE" || type === "TRUE_FALSE") && (
          <AnswerItemsEditor items={answerItems} onChange={setAnswerItems} type={type} />
        )}
        {type === "SHORT_ANSWER" && (
          <Field
            label="Đáp án ngắn"
            required
            hint="Nhập từ 1 đến 4 ký tự, bắt đầu từ ô bên trái; các ô bên phải có thể để trống. Dấu trừ và dấu phẩy cũng chiếm một ô."
          >
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              inputMode="decimal"
              maxLength={4}
              onChange={(event) => setShortAnswer(event.target.value)}
              pattern="-?[0-9]+(,[0-9]+)?"
              placeholder="1,5"
              required
              value={shortAnswer}
            />
          </Field>
        )}
        {type === "ESSAY" && (
          <Field label={importReview ? "Hướng dẫn chấm" : "Hướng dẫn chấm / rubric"} required>
            <textarea
              className="border-line focus:border-brand mt-2 min-h-36 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              maxLength={10000}
              onChange={(event) => setGradingGuide(event.target.value)}
              placeholder="Nêu các ý bắt buộc, thang điểm và tiêu chí đánh giá"
              required
              value={gradingGuide}
            />
          </Field>
        )}
        <Field label="Môn học" required>
          <SubjectInput
            defaultValue={draftInitial?.subject ?? ""}
            maxLength={120}
            name="subject"
            placeholder="Toán, Ngữ văn, Vật lý..."
            required
          />
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Thời gian dự kiến (giây)" required>
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue={draftInitial?.expectedTimeSeconds ?? 60}
              max={7200}
              min={10}
              name="expectedTimeSeconds"
              required
              type="number"
            />
          </Field>
        </div>
        <Field label="Mức độ nhận thức" required>
          <select
            className="border-line focus:border-brand mt-2 w-full cursor-pointer rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={draftInitial?.cognitiveLevel ?? "THONG_HIEU"}
            name="cognitiveLevel"
          >
            {Object.entries(cognitiveNames).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Nguồn">
          <input
            className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={draftInitial?.source ?? ""}
            maxLength={500}
            name="source"
            placeholder="Tên đề, sách, tài liệu hoặc đường dẫn tham khảo"
          />
        </Field>
        <Field label="Phạm vi sở hữu" required>
          <select
            className="border-line focus:border-brand mt-2 w-full cursor-pointer rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={draftInitial?.visibility ?? "PRIVATE"}
            name="visibility"
            disabled={importReview}
          >
            {userManagedVisibilities
              .filter((value) =>
                importReview
                  ? value === "PRIVATE"
                  : value !== "PLATFORM" ||
                    draftInitial?.visibility === "PLATFORM" ||
                    hasPermission(session, "CONTENT_PUBLISH", workspace.workspaceId),
              )
              .map((value) => (
                <option key={value} value={value}>
                  {visibilityNames[value]}
                </option>
              ))}
          </select>
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Tài liệu gốc">
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue={draftInitial?.sourceDocument ?? ""}
              maxLength={500}
              name="sourceDocument"
              placeholder="Tên hoặc mã tài liệu"
            />
          </Field>
          <Field label="Phiên bản nguồn">
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue={draftInitial?.sourceVersion ?? ""}
              maxLength={200}
              name="sourceVersion"
              placeholder="Ví dụ: 2026.1 hoặc SHA-256"
            />
          </Field>
          <Field label="Đề thi nguồn">
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue={draftInitial?.sourceExam ?? ""}
              maxLength={500}
              name="sourceExam"
              placeholder="Tên hoặc mã đề"
            />
          </Field>
          <Field label="Lô nhập">
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue={draftInitial?.importBatch ?? ""}
              maxLength={200}
              name="importBatch"
              placeholder="Mã lô nhập"
            />
          </Field>
          <Field label="Trang">
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue={draftInitial?.sourcePage ?? ""}
              min={1}
              name="sourcePage"
              type="number"
            />
          </Field>
        </div>
        {stored && stored.concepts.length > 0 && (
          <div className="border-line my-4 rounded-lg border p-3">
            <p>Tag cũ: {stored.concepts.join(", ")}</p>
            <p>Các tag này sẽ được gỡ khi lưu. Nên thay bằng khái niệm trong chương trình.</p>
            {["READY", "REVIEW", "APPROVED"].includes(stored.lifecycle) && !concepts.length && (
              <p>Câu hỏi này cần chọn ít nhất một khái niệm trong chương trình để lưu.</p>
            )}
          </div>
        )}
        {importReview && lockedConcepts?.length ? (
          <div className="min-w-0 space-y-2">
            <p className="font-medium">Khái niệm đã xác nhận</p>
            <ul aria-label="Khái niệm đã xác nhận" className="flex flex-wrap gap-2">
              {lockedConcepts.map(({ conceptId, name }) => (
                <li
                  className="bg-success/10 text-success max-w-full rounded-full px-3 py-1 text-sm [overflow-wrap:anywhere]"
                  key={conceptId}
                >
                  {name}
                </li>
              ))}
            </ul>
          </div>
        ) : importReview ? (
          <Field label="Khái niệm" hint="Phân tách tối đa 12 khái niệm bằng dấu phẩy.">
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
              defaultValue={draftInitial?.concepts.join(", ") ?? ""}
              name="concepts"
              placeholder="Hàm số, đạo hàm, cực trị"
            />
          </Field>
        ) : (
          <ConceptPicker
            session={session}
            tenantId={workspace.workspaceId}
            selected={concepts}
            primaryConceptId={primaryConceptId}
            error={conceptError}
            onChange={(next, primary) => {
              setConcepts(next);
              setPrimaryConceptId(primary);
            }}
          />
        )}
      </fieldset>
      <div className="mt-7 flex flex-wrap gap-3">
        <Button
          className="bg-brand cursor-pointer rounded-xl px-5 py-3 font-semibold text-white disabled:cursor-wait disabled:opacity-60"
          disabled={saving || blocked || locked || saveDisabled || !content.trim()}
          type="submit"
        >
          {saving ? "Đang lưu…" : "Lưu câu hỏi"}
        </Button>
        <Button
          className="border-line cursor-pointer rounded-xl border px-5 py-3 font-semibold"
          onClick={onCancel}
          type="button"
        >
          Hủy
        </Button>
      </div>
      {saveHint}
    </motion.form>
  );
}

function AnswerItemsEditor({
  items,
  onChange,
  type,
}: {
  items: AnswerItem[];
  onChange: (items: AnswerItem[]) => void;
  type: "MULTIPLE_CHOICE" | "TRUE_FALSE";
}) {
  return (
    <fieldset className="border-line mt-5 rounded-xl border p-4">
      <legend className="px-2 text-sm font-semibold">
        {type === "MULTIPLE_CHOICE" ? "Bốn phương án và một đáp án đúng" : "Bốn ý đúng / sai"}
      </legend>
      <div className="grid gap-3">
        {items.map((item, index) => (
          <div
            className="grid grid-cols-[auto_minmax(0,1fr)] items-center gap-3 sm:grid-cols-[auto_minmax(0,1fr)_auto]"
            key={item.itemKey}
          >
            <strong>{item.itemKey}</strong>
            <input
              className="border-line focus:border-brand min-w-0 rounded-xl border bg-transparent px-4 py-3 outline-none"
              maxLength={10000}
              onChange={(event) =>
                onChange(
                  items.map((value, i) =>
                    i === index ? { ...value, content: event.target.value } : value,
                  ),
                )
              }
              placeholder={
                type === "TRUE_FALSE" ? `Nội dung ý ${item.itemKey}` : `Phương án ${item.itemKey}`
              }
              required
              value={item.content}
            />
            {type === "MULTIPLE_CHOICE" ? (
              <label className="col-start-2 flex items-center gap-2 text-sm sm:col-start-auto">
                <input
                  checked={item.correct}
                  name="correct-option"
                  onChange={() =>
                    onChange(items.map((value, i) => ({ ...value, correct: i === index })))
                  }
                  type="radio"
                />
                Đúng
              </label>
            ) : (
              <select
                aria-label={`Đáp án ý ${item.itemKey}`}
                className="border-line col-start-2 rounded-lg border bg-transparent px-3 py-2 sm:col-start-auto"
                onChange={(event) =>
                  onChange(
                    items.map((value, i) =>
                      i === index ? { ...value, correct: event.target.value === "true" } : value,
                    ),
                  )
                }
                value={String(item.correct)}
              >
                <option value="true">Đúng</option>
                <option value="false">Sai</option>
              </select>
            )}
          </div>
        ))}
      </div>
    </fieldset>
  );
}

function AnswerConfiguration({
  question,
}: {
  question: Pick<
    QuestionRevision,
    "type" | "answerItems" | "shortAnswer" | "shortAnswerMaxLength" | "gradingGuide"
  >;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  if (!question.type) {
    return (
      <Metadata
        label="Cấu hình đáp án"
        value="Câu hỏi được tạo trước khi hệ thống hỗ trợ loại câu hỏi. Hãy chọn Chỉnh sửa để bổ sung."
        wide
      />
    );
  }
  if (question.type === "SHORT_ANSWER") {
    return (
      <Metadata
        label="Đáp án"
        value={`${question.shortAnswer} (tối đa ${question.shortAnswerMaxLength} ký tự)`}
        wide
      />
    );
  }
  if (question.type === "ESSAY") {
    return (
      <div className="sm:col-span-2">
        <dt className="text-muted text-xs font-bold uppercase tracking-wide">
          Hướng dẫn chấm / rubric
        </dt>
        <dd>
          <QuestionContent
            value={question.gradingGuide ?? ""}
            session={session}
            workspaceId={workspace.workspaceId}
          />
        </dd>
      </div>
    );
  }
  return (
    <div className="rounded-xl bg-slate-50 p-4 sm:col-span-2">
      <dt className="text-muted text-xs font-bold uppercase tracking-wide">Đáp án</dt>
      <dd className="mt-3 grid gap-2">
        {(question.answerItems ?? []).map((item) => (
          <div className="flex gap-2" key={item.itemKey}>
            <strong>{item.itemKey}.</strong>
            <div className="flex-1">
              <QuestionContent
                value={item.content}
                session={session}
                workspaceId={workspace.workspaceId}
              />
            </div>
            <span className={item.correct ? "text-emerald-700" : "text-muted"}>
              {question.type === "TRUE_FALSE"
                ? item.correct
                  ? "Đúng"
                  : "Sai"
                : item.correct
                  ? "Đáp án đúng"
                  : ""}
            </span>
          </div>
        ))}
      </dd>
    </div>
  );
}

function Field({
  label,
  hint,
  required = false,
  children,
}: {
  label: string;
  hint?: string;
  required?: boolean;
  children: ReactNode;
}) {
  return (
    <label className="mt-5 block text-sm font-semibold">
      {label} {required && <span className="text-brand">*</span>}
      {children}
      {hint && <span className="text-muted mt-2 block text-xs font-normal">{hint}</span>}
    </label>
  );
}

function InfoTooltip({ text }: { text: string }) {
  const tooltipId = useId();
  return (
    <span className="group relative inline-flex">
      <span
        aria-label="Thông tin trợ giúp"
        aria-describedby={tooltipId}
        tabIndex={0}
        className="help-indicator border-line text-muted grid size-6 cursor-help place-items-center rounded-full border text-xs font-bold"
      >
        ?
      </span>
      <span
        id={tooltipId}
        role="tooltip"
        className="bg-ink pointer-events-none absolute right-0 top-8 z-30 hidden w-64 max-w-[calc(100vw-3rem)] rounded-lg px-3 py-2 text-center text-xs font-medium leading-5 text-white shadow-lg group-focus-within:block group-hover:block"
      >
        {text}
      </span>
    </span>
  );
}

function Metadata({
  label,
  value,
  wide = false,
}: {
  label: string;
  value: ReactNode;
  wide?: boolean;
}) {
  return (
    <div className={`rounded-xl bg-slate-50 p-4 ${wide ? "sm:col-span-2" : ""}`}>
      <dt className="text-muted text-xs font-bold uppercase tracking-wide">{label}</dt>
      <dd className="mt-2 break-words font-semibold">{value}</dd>
    </div>
  );
}

function Badge({ children }: { children: ReactNode }) {
  return (
    <span className="bg-brand-soft text-brand rounded-full px-2.5 py-1 text-xs font-bold">
      {children}
    </span>
  );
}

function CognitiveBadge({ level }: { level: CognitiveLevel }) {
  return (
    <span
      className={`rounded-full px-2.5 py-1 text-xs font-bold ring-1 ring-inset ${cognitiveBadgeClasses[level]}`}
    >
      {cognitiveNames[level]}
    </span>
  );
}

function formatDuration(seconds: number) {
  if (seconds < 60) return `${seconds} giây`;
  const minutes = Math.floor(seconds / 60);
  const remaining = seconds % 60;
  return remaining ? `${minutes} phút ${remaining} giây` : `${minutes} phút`;
}

function messageOf(reason: unknown) {
  if (reason instanceof ApiError && reason.fieldErrors.length) {
    return [reason.message, ...reason.fieldErrors.map((error) => error.message)].join(" ");
  }
  return reason instanceof Error ? reason.message : "Không thể xử lý yêu cầu lúc này.";
}

function QuestionChanges({
  base,
  draft,
  baseConcepts,
  draftConcepts,
  latest,
}: {
  base: SaveQuestionInput;
  draft: SaveQuestionInput;
  baseConcepts: QuestionDraft["concepts"];
  draftConcepts: QuestionDraft["concepts"];
  latest: Question;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  const current = questionInput(latest);
  function display(input: SaveQuestionInput, key: QuestionEditKey): ReactNode {
    switch (key) {
      case "answerConfiguration":
        return (
          <dl>
            <dt className="font-bold">{typeNames[input.type]}</dt>
            <AnswerConfiguration question={input} />
          </dl>
        );
      case "visibility":
        return visibilityNames[input.visibility];
      case "cognitiveLevel":
        return cognitiveNames[input.cognitiveLevel];
      case "conceptSelection":
        return conceptSelectionText(
          input,
          input === base
            ? baseConcepts
            : input === draft
              ? draftConcepts
              : (latest.conceptMappings ?? []),
        );
      case "content":
        return (
          <QuestionContent
            value={input[key] ?? ""}
            session={session}
            workspaceId={workspace.workspaceId}
          />
        );
      default:
        return String(input[key] ?? "Không khai báo") || "Không khai báo";
    }
  }
  return (
    <dl className="my-3 space-y-3">
      {questionEditKeys(current)
        .filter(
          (key) =>
            questionFieldChanged(base, draft, key) || questionFieldChanged(base, current, key),
        )
        .map((key) => (
          <div key={key}>
            <dt className="font-bold">
              {questionFieldLabels[key]} ·{" "}
              {questionFieldChanged(base, draft, key)
                ? questionFieldChanged(base, current, key)
                  ? "Cả hai sửa"
                  : "Bạn sửa"
                : "Người khác sửa"}
            </dt>
            <dd className="grid gap-2 break-words sm:grid-cols-3">
              <div className="rounded-lg border p-3">
                <p className="text-muted text-xs">Bản gốc</p>
                {display(base, key)}
              </div>
              <div className="rounded-lg border p-3">
                <p className="text-muted text-xs">Mới nhất</p>
                {display(current, key)}
              </div>
              <div className="rounded-lg border p-3">
                <p className="text-muted text-xs">Đang sửa</p>
                {display(draft, key)}
              </div>
            </dd>
          </div>
        ))}
    </dl>
  );
}

const questionFieldLabels: Record<QuestionEditKey, string> = {
  content: "Nội dung",
  answerConfiguration: "Loại câu hỏi và đáp án",
  subject: "Môn học",
  expectedTimeSeconds: "Thời gian dự kiến",
  cognitiveLevel: "Mức độ nhận thức",
  visibility: "Phạm vi sở hữu",
  conceptSelection: "Khái niệm trong chương trình",
  source: "Nguồn",
  sourceDocument: "Tài liệu gốc",
  sourceVersion: "Phiên bản nguồn",
  sourceExam: "Đề thi nguồn",
  importBatch: "Lô nhập",
  sourcePage: "Trang",
};

function draftText(input: SaveQuestionInput, concepts: QuestionDraft["concepts"]): string {
  return questionEditKeys(input)
    .map((key) => {
      const value =
        key === "answerConfiguration"
          ? [
              typeNames[input.type],
              ...input.answerItems.map(
                (item) => `${item.itemKey}. ${item.content} (${item.correct ? "Đúng" : "Sai"})`,
              ),
              input.shortAnswer,
              input.gradingGuide,
            ]
              .filter(Boolean)
              .join("\n")
          : key === "conceptSelection"
            ? conceptSelectionText(input, concepts)
            : Array.isArray(input[key])
              ? input[key].join(", ")
              : input[key];
      return `${questionFieldLabels[key]}: ${value ?? ""}`;
    })
    .join("\n\n");
}
