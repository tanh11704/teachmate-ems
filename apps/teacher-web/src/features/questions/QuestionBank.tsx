import { useCallback, useEffect, useState, type ReactNode, type SyntheticEvent } from "react";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import {
  createQuestion,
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
import { QuestionTypePreview } from "./QuestionTypePreview";
import { QuestionDeleteAction } from "./QuestionDeleteAction";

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
  DRAFT: "Nháp",
  READY: "Sẵn sàng",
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
  return {
    query: params.get("q") || undefined,
    subject: params.get("subject") || undefined,
    concept: params.get("concept") || undefined,
    difficulty: (params.get("difficulty") as EmpiricalDifficulty | null) || undefined,
    cognitiveLevel: cognitiveLevel || undefined,
    lifecycle: (params.get("lifecycle") as QuestionLifecycle | null) || undefined,
    quality: (params.get("quality") as QuestionQuality | null) || undefined,
    exposure: (params.get("exposure") as QuestionExposure | null) || undefined,
    visibility: (params.get("visibility") as QuestionVisibility | null) || undefined,
    page: Number.isInteger(page) && page >= 0 ? page : 0,
    size: [20, 50, 100].includes(size) ? size : defaultPageSize,
  };
}

function syncFiltersToUrl(filters: QuestionFilters) {
  const params = new URLSearchParams();
  if (filters.query) params.set("q", filters.query);
  if (filters.subject) params.set("subject", filters.subject);
  if (filters.concept) params.set("concept", filters.concept);
  if (filters.difficulty) params.set("difficulty", filters.difficulty);
  if (filters.cognitiveLevel) params.set("cognitiveLevel", filters.cognitiveLevel);
  if (filters.lifecycle) params.set("lifecycle", filters.lifecycle);
  if (filters.quality) params.set("quality", filters.quality);
  if (filters.exposure) params.set("exposure", filters.exposure);
  if (filters.visibility) params.set("visibility", filters.visibility);
  if ((filters.page ?? 0) > 0) params.set("page", String(filters.page));
  if ((filters.size ?? defaultPageSize) !== defaultPageSize)
    params.set("size", String(filters.size));
  const search = params.toString();
  window.history.replaceState(null, "", `${window.location.pathname}${search ? `?${search}` : ""}`);
}

export function QuestionBank() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const canAuthor = Boolean(
    session && workspace && hasPermission(session, "CONTENT_AUTHOR", workspace.workspaceId),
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
  const [editing, setEditing] = useState<Question | "new" | null>(null);
  const [filters, setFilters] = useState<QuestionFilters>(filtersFromUrl);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(
    async (nextFilters: QuestionFilters) => {
      if (!session || !workspace) return;
      setLoading(true);
      setError("");
      try {
        const result = await searchQuestions(
          apiBaseUrl,
          session,
          workspace.workspaceId,
          nextFilters,
        );
        setQuestionPage(result);
        setSelected((current) => result.items.find((item) => item.id === current?.id) ?? null);
        syncFiltersToUrl(nextFilters);
      } catch (reason) {
        setError(messageOf(reason));
      } finally {
        setLoading(false);
      }
    },
    [session, workspace],
  );

  useEffect(() => {
    setQuestionPage((current) => ({ ...current, items: [], totalItems: 0, totalPages: 0 }));
    setSelected(null);
    setEditing(null);
    const initialFilters = filtersFromUrl();
    setFilters(initialFilters);
    void load(initialFilters);
  }, [load]);

  if (!session || !workspace) return null;

  async function save(input: SaveQuestionInput) {
    setSaving(true);
    setError("");
    try {
      const saved =
        editing === "new"
          ? await createQuestion(apiBaseUrl, session!, workspace!.workspaceId, input)
          : await updateQuestion(apiBaseUrl, session!, workspace!.workspaceId, editing!.id, input);
      await load({ ...filters, page: 0 });
      setSelected(saved);
      setEditing(null);
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setSaving(false);
    }
  }

  return (
    <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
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
          <button
            className="bg-brand cursor-pointer rounded-xl px-5 py-3 font-semibold text-white shadow-sm transition hover:opacity-90"
            onClick={() => setEditing("new")}
            type="button"
          >
            Tạo câu hỏi
          </button>
        )}
      </div>

      {error && (
        <p className="mt-6 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          {error}
        </p>
      )}

      <QuestionFiltersForm
        filters={filters}
        onApply={(next) => {
          const applied = { ...next, page: 0, size: filters.size ?? defaultPageSize };
          setFilters(applied);
          void load(applied);
        }}
      />

      <div className="mt-6">
        <QuestionList
          loading={loading}
          questionPage={questionPage}
          selectedId={selected?.id}
          onSelect={(question) => {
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
          onClose={() => setEditing(null)}
        >
          <QuestionEditor
            initial={editing === "new" ? null : editing}
            saving={saving}
            onCancel={() => setEditing(null)}
            onSave={save}
          />
        </QuestionModal>
      ) : selected ? (
        <QuestionModal label="Chi tiết câu hỏi" onClose={() => setSelected(null)}>
          <QuestionDetail
            question={selected}
            canAuthor={canAuthor}
            onEdit={() => setEditing(selected)}
            onDeleted={async () => {
              setSelected(null);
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
  onApply,
}: {
  filters: QuestionFilters;
  onApply: (filters: QuestionFilters) => void;
}) {
  function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    onApply({
      query: String(form.get("query") ?? "").trim() || undefined,
      subject: String(form.get("subject") ?? "").trim() || undefined,
      concept: String(form.get("concept") ?? "").trim() || undefined,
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
    filters.concept ||
    filters.difficulty ||
    filters.cognitiveLevel ||
    filters.lifecycle ||
    filters.quality ||
    filters.exposure ||
    filters.visibility,
  );
  return (
    <form className="border-line bg-paper mt-9 rounded-2xl border p-4 shadow-sm" onSubmit={submit}>
      <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_auto]">
        <label className="sr-only" htmlFor="question-query">
          Tìm câu hỏi
        </label>
        <input
          className="border-line focus:border-brand min-w-0 rounded-xl border bg-transparent px-4 py-3 outline-none"
          defaultValue={filters.query}
          id="question-query"
          name="query"
          placeholder="Tìm theo nội dung hoặc nguồn"
        />
        <button
          className="bg-ink cursor-pointer rounded-xl px-6 py-3 font-semibold text-white"
          type="submit"
        >
          Tìm kiếm
        </button>
      </div>
      <details className="mt-3" open={hasAdvancedFilters}>
        <summary className="text-brand cursor-pointer py-2 text-sm font-bold">
          Bộ lọc nâng cao
        </summary>
        <div className="mt-2 grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <input
            aria-label="Môn học"
            className="border-line focus:border-brand min-w-0 rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={filters.subject}
            name="subject"
            placeholder="Môn học, ví dụ: Toán"
          />
          <input
            aria-label="Khái niệm"
            className="border-line focus:border-brand min-w-0 rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={filters.concept}
            name="concept"
            placeholder="Khái niệm, ví dụ: Đạo hàm"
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
          <FilterSelect defaultValue={filters.visibility} name="visibility" label="Phạm vi sở hữu">
            {userManagedVisibilities.map((value) => (
              <option key={value} value={value}>
                {visibilityNames[value]}
              </option>
            ))}
          </FilterSelect>
        </div>
        <div className="mt-4 flex flex-wrap gap-3">
          <button
            className="bg-brand cursor-pointer rounded-xl px-5 py-3 text-sm font-semibold text-white"
            type="submit"
          >
            Áp dụng bộ lọc
          </button>
          <button
            className="border-line cursor-pointer rounded-xl border px-5 py-3 text-sm font-semibold"
            onClick={(event) => {
              event.currentTarget.form?.reset();
              onApply({});
            }}
            type="button"
          >
            Xóa bộ lọc
          </button>
        </div>
      </details>
    </form>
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
    <label>
      <span className="sr-only">{label}</span>
      <select
        className="border-line focus:border-brand h-full w-full cursor-pointer rounded-xl border bg-transparent px-4 py-3 outline-none"
        defaultValue={defaultValue ?? ""}
        name={name}
      >
        <option value="">{label}: Tất cả</option>
        {children}
      </select>
    </label>
  );
}

function QuestionList({
  loading,
  questionPage,
  selectedId,
  onSelect,
  onPageChange,
  onPageSizeChange,
}: {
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
          <h2 className="text-xl font-bold">Câu hỏi</h2>
          <InfoTooltip text="Chọn một câu hỏi để xem đầy đủ nội dung, đáp án và metadata." />
        </div>
        <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-sm font-bold">
          {questionPage.totalItems}
        </span>
      </div>
      {loading ? (
        <p className="text-muted py-12 text-center">Đang tải câu hỏi…</p>
      ) : questionPage.items.length === 0 ? (
        <p className="text-muted mt-5 rounded-xl bg-slate-50 p-6 text-center text-sm">
          Chưa có câu hỏi phù hợp với bộ lọc.
        </p>
      ) : (
        <div className="mt-5 grid gap-3 md:grid-cols-2">
          {questionPage.items.map((question) => (
            <button
              aria-pressed={selectedId === question.id}
              className={`cursor-pointer rounded-xl border p-5 text-left transition ${selectedId === question.id ? "border-brand bg-brand-soft" : "border-line hover:border-brand/40"}`}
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
              {question.concepts.length > 0 && (
                <p className="text-muted mt-3 truncate text-xs">{question.concepts.join(" · ")}</p>
              )}
            </button>
          ))}
        </div>
      )}
      {!loading && questionPage.totalItems > 0 && (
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
  canAuthor,
  onEdit,
  onDeleted,
}: {
  question: Question;
  canAuthor: boolean;
  onEdit: () => void;
  onDeleted: () => Promise<void>;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  const [revision, setRevision] = useState<QuestionRevision | null>(null);
  const [revisionStatus, setRevisionStatus] = useState("");
  const [revisionLoading, setRevisionLoading] = useState(false);
  const [audit, setAudit] = useState<QuestionAuditEntry[]>([]);
  const [auditError, setAuditError] = useState("");
  const [auditLoading, setAuditLoading] = useState(true);
  useEffect(() => {
    let active = true;
    setRevision(null);
    setRevisionStatus("");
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
          setAuditError("Không thể tải lịch sử sở hữu và nguồn gốc.");
          setAuditLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [question.id, session, workspace.workspaceId]);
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
        {canAuthor && question.authorId === session.user.id && (
          <button
            className="border-line hover:border-brand hover:text-brand cursor-pointer rounded-xl border px-4 py-2 text-sm font-semibold transition"
            onClick={onEdit}
            type="button"
          >
            Chỉnh sửa
          </button>
        )}
      </div>
      {question.visibility === "PRIVATE" && (
        <p className="text-muted mt-4 text-sm">
          Khi phát hành, người chấm của đề sẽ xem được nội dung và đáp án phiên bản v
          {question.version}. Câu hỏi trong ngân hàng vẫn Riêng tư.
        </p>
      )}
      {canAuthor && question.authorId === session.user.id && (
        <QuestionDeleteAction
          key={question.id}
          baseUrl={apiBaseUrl}
          session={session}
          workspaceId={workspace.workspaceId}
          question={question}
          onDeleted={onDeleted}
        />
      )}
      <div className="question-content mt-7 text-lg leading-8">
        <QuestionContent
          session={session}
          value={question.content}
          workspaceId={workspace.workspaceId}
        />
      </div>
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
        <Metadata label="Mức sử dụng" value={exposureNames[question.exposure]} />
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
        <Metadata
          label="Khái niệm"
          value={question.concepts.length ? question.concepts.join(", ") : "Chưa gắn khái niệm"}
          wide
        />
      </dl>
      <p className="text-muted mt-5 text-sm" role="status">
        {auditLoading
          ? "Đang tải lịch sử…"
          : auditError || (audit.length === 0 ? "Chưa có lịch sử." : "")}
      </p>
      {audit.length > 0 && (
        <section className="border-line mt-7 border-t pt-5">
          <h3 className="font-bold">Lịch sử sở hữu và nguồn gốc</h3>
          <ol className="mt-3 space-y-2 text-sm">
            {audit.map((entry) => (
              <li className="border-line rounded-lg border p-3" key={entry.version}>
                <button
                  type="button"
                  disabled={revisionLoading}
                  className="text-brand underline"
                  onClick={async () => {
                    setRevisionLoading(true);
                    setRevision(null);
                    setRevisionStatus("Đang tải phiên bản…");
                    try {
                      setRevision(
                        await getQuestionRevision(
                          apiBaseUrl,
                          session,
                          workspace.workspaceId,
                          question.id,
                          entry.version,
                        ),
                      );
                      setRevisionStatus("");
                    } catch {
                      setRevisionStatus(
                        "Không thể tải phiên bản. Lịch sử trước khi nâng cấp có thể chưa được lưu.",
                      );
                    } finally {
                      setRevisionLoading(false);
                    }
                  }}
                >
                  Xem v{entry.version}
                </button>{" "}
                · {entry.action === "CREATED" ? "Tạo" : "Cập nhật"} ·{" "}
                {visibilityNames[entry.visibility]}
                <div className="text-muted mt-1">
                  {new Date(entry.occurredAt).toLocaleString("vi-VN", {
                    timeZone: "Asia/Ho_Chi_Minh",
                  })}
                  {` · ${question.authorEmail}`}
                </div>
                <div className="text-muted mt-1">
                  {entry.sourceDocument || "Không có tài liệu"}
                  {entry.source ? ` · ${entry.source}` : ""}
                  {entry.sourceExam ? ` · ${entry.sourceExam}` : ""}
                  {entry.sourcePage ? ` · trang ${entry.sourcePage}` : ""}
                  {entry.importBatch ? ` · lô ${entry.importBatch}` : ""}
                </div>
              </li>
            ))}
          </ol>
          <p role="status">{revisionStatus}</p>
          {revision && revision.id === question.id && (
            <section className="mt-4 space-y-2" aria-label="Nội dung phiên bản">
              <h4 className="font-bold">Phiên bản {revision.version}</h4>
              <QuestionContent
                value={revision.content}
                session={session}
                workspaceId={workspace.workspaceId}
              />
              {revision.answerItems.map((item) => (
                <p key={item.itemKey}>
                  {item.itemKey}: {item.content} · {item.correct ? "Đúng" : "Sai"}
                </p>
              ))}
              {revision.shortAnswer && <p>Đáp án: {revision.shortAnswer}</p>}
              {revision.gradingGuide && (
                <QuestionContent
                  value={revision.gradingGuide}
                  session={session}
                  workspaceId={workspace.workspaceId}
                />
              )}
            </section>
          )}
        </section>
      )}
    </motion.aside>
  );
}

function QuestionEditor({
  initial,
  saving,
  onCancel,
  onSave,
}: {
  initial: Question | null;
  saving: boolean;
  onCancel: () => void;
  onSave: (input: SaveQuestionInput) => Promise<void>;
}) {
  const session = useAuthSession()!.session!;
  const workspace = useActiveWorkspace()!.activeWorkspace!;
  const [content, setContent] = useState(initial?.content ?? "");
  const [type, setType] = useState<QuestionType>(initial?.type ?? "MULTIPLE_CHOICE");
  const [answerItems, setAnswerItems] = useState<AnswerItem[]>(
    initial?.answerItems?.length
      ? initial.answerItems
      : (["A", "B", "C", "D"] as const).map((itemKey, index) => ({
          itemKey,
          content: "",
          correct: index === 0,
        })),
  );
  const [shortAnswer, setShortAnswer] = useState(initial?.shortAnswer ?? "");
  const [gradingGuide, setGradingGuide] = useState(initial?.gradingGuide ?? "");
  const [previewing, setPreviewing] = useState(false);

  function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    void onSave({
      content,
      type,
      answerItems: type === "MULTIPLE_CHOICE" || type === "TRUE_FALSE" ? answerItems : [],
      shortAnswer: type === "SHORT_ANSWER" ? shortAnswer : null,
      shortAnswerMaxLength: type === "SHORT_ANSWER" ? 4 : null,
      gradingGuide: type === "ESSAY" ? gradingGuide : null,
      subject: String(form.get("subject") ?? ""),
      expectedTimeSeconds: Number(form.get("expectedTimeSeconds")),
      cognitiveLevel: String(form.get("cognitiveLevel")) as CognitiveLevel,
      lifecycle: String(form.get("lifecycle")) as QuestionLifecycle,
      visibility: String(form.get("visibility")) as QuestionVisibility,
      source: String(form.get("source") ?? ""),
      sourceDocument: String(form.get("sourceDocument") ?? ""),
      sourceVersion: String(form.get("sourceVersion") ?? ""),
      sourceExam: String(form.get("sourceExam") ?? ""),
      importBatch: String(form.get("importBatch") ?? ""),
      sourcePage: form.get("sourcePage") ? Number(form.get("sourcePage")) : null,
      expectedVersion: initial?.version,
      concepts: String(form.get("concepts") ?? "")
        .split(",")
        .map((value) => value.trim())
        .filter(Boolean),
    });
  }
  return (
    <motion.form
      className="p-5 sm:p-7"
      initial={{ opacity: 0, x: 12 }}
      animate={{ opacity: 1, x: 0 }}
      onSubmit={submit}
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">Editor</p>
          <h2 className="mt-2 text-2xl font-bold">
            {initial ? "Chỉnh sửa metadata" : "Câu hỏi mới"}
          </h2>
        </div>
        {type !== "ESSAY" && (
          <button
            className="border-brand text-brand hover:bg-brand-soft cursor-pointer rounded-xl border px-4 py-2 text-sm font-semibold transition"
            onClick={() => setPreviewing((current) => !current)}
            type="button"
          >
            {previewing ? "Ẩn xem trước" : "Xem trước như học sinh"}
          </button>
        )}
      </div>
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
        <Field label="Hướng dẫn chấm / rubric" required>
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
        <input
          className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
          defaultValue={initial?.subject ?? ""}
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
            defaultValue={initial?.expectedTimeSeconds ?? 60}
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
          defaultValue={initial?.cognitiveLevel ?? "THONG_HIEU"}
          name="cognitiveLevel"
        >
          {Object.entries(cognitiveNames).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Trạng thái" required>
        <select
          className="border-line focus:border-brand mt-2 w-full cursor-pointer rounded-xl border bg-transparent px-4 py-3 outline-none"
          defaultValue={initial?.lifecycle ?? "DRAFT"}
          name="lifecycle"
        >
          {Object.entries(lifecycleNames).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Nguồn">
        <input
          className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
          defaultValue={initial?.source ?? ""}
          maxLength={500}
          name="source"
          placeholder="Tên đề, sách, tài liệu hoặc đường dẫn tham khảo"
        />
      </Field>
      <Field label="Phạm vi sở hữu" required>
        <select
          className="border-line focus:border-brand mt-2 w-full cursor-pointer rounded-xl border bg-transparent px-4 py-3 outline-none"
          defaultValue={initial?.visibility ?? "PRIVATE"}
          name="visibility"
        >
          {userManagedVisibilities.map((value) => (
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
            defaultValue={initial?.sourceDocument ?? ""}
            maxLength={500}
            name="sourceDocument"
            placeholder="Tên hoặc mã tài liệu"
          />
        </Field>
        <Field label="Phiên bản nguồn">
          <input
            className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={initial?.sourceVersion ?? ""}
            maxLength={200}
            name="sourceVersion"
            placeholder="Ví dụ: 2026.1 hoặc SHA-256"
          />
        </Field>
        <Field label="Đề thi nguồn">
          <input
            className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={initial?.sourceExam ?? ""}
            maxLength={500}
            name="sourceExam"
            placeholder="Tên hoặc mã đề"
          />
        </Field>
        <Field label="Lô nhập">
          <input
            className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={initial?.importBatch ?? ""}
            maxLength={200}
            name="importBatch"
            placeholder="Mã lô nhập"
          />
        </Field>
        <Field label="Trang">
          <input
            className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
            defaultValue={initial?.sourcePage ?? ""}
            min={1}
            name="sourcePage"
            type="number"
          />
        </Field>
      </div>
      <Field label="Khái niệm" hint="Phân tách tối đa 12 khái niệm bằng dấu phẩy.">
        <input
          className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 outline-none"
          defaultValue={initial?.concepts.join(", ") ?? ""}
          name="concepts"
          placeholder="Hàm số, đạo hàm, cực trị"
        />
      </Field>
      <div className="mt-7 flex flex-wrap gap-3">
        <button
          className="bg-brand cursor-pointer rounded-xl px-5 py-3 font-semibold text-white disabled:cursor-wait disabled:opacity-60"
          disabled={saving || !content.trim()}
          type="submit"
        >
          {saving ? "Đang lưu…" : "Lưu câu hỏi"}
        </button>
        <button
          className="border-line cursor-pointer rounded-xl border px-5 py-3 font-semibold"
          onClick={onCancel}
          type="button"
        >
          Hủy
        </button>
      </div>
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

function AnswerConfiguration({ question }: { question: Question }) {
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
    return <Metadata label="Hướng dẫn chấm / rubric" value={question.gradingGuide ?? ""} wide />;
  }
  return (
    <div className="rounded-xl bg-slate-50 p-4 sm:col-span-2">
      <dt className="text-muted text-xs font-bold uppercase tracking-wide">Đáp án</dt>
      <dd className="mt-3 grid gap-2">
        {(question.answerItems ?? []).map((item) => (
          <div className="flex gap-2" key={item.itemKey}>
            <strong>{item.itemKey}.</strong>
            <span className="flex-1">{item.content}</span>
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

function QuestionModal({
  label,
  children,
  onClose,
}: {
  label: string;
  children: ReactNode;
  onClose: () => void;
}) {
  useEffect(() => {
    function closeOnEscape(event: KeyboardEvent) {
      if (event.key === "Escape") onClose();
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, [onClose]);

  return (
    <div
      aria-label={label}
      aria-modal="true"
      className="fixed inset-0 z-50 grid place-items-center bg-slate-950/45 p-3 backdrop-blur-sm sm:p-6"
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
      role="dialog"
    >
      <div className="bg-paper relative max-h-[calc(100dvh-1.5rem)] w-full max-w-4xl overflow-y-auto overscroll-contain rounded-2xl shadow-2xl sm:max-h-[calc(100dvh-3rem)]">
        <div className="border-line bg-paper sticky top-0 z-30 flex min-h-16 items-center justify-between border-b px-5 py-3 sm:px-7">
          <span className="text-muted text-sm font-bold">{label}</span>
          <button
            aria-label={`Đóng ${label.toLocaleLowerCase("vi")}`}
            className="border-line hover:bg-brand-soft grid size-10 cursor-pointer place-items-center rounded-xl border bg-transparent text-2xl font-medium leading-none transition"
            onClick={onClose}
            type="button"
          >
            <span aria-hidden="true">×</span>
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}

function InfoTooltip({ text }: { text: string }) {
  return (
    <span className="group relative inline-flex">
      <span
        aria-label={text}
        className="border-line text-muted grid size-6 cursor-help place-items-center rounded-full border text-xs font-bold"
      >
        ?
      </span>
      <span className="bg-ink pointer-events-none absolute left-1/2 top-8 z-10 hidden w-64 -translate-x-1/2 rounded-lg px-3 py-2 text-center text-xs font-medium leading-5 text-white shadow-lg group-hover:block">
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
  value: string;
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
  return reason instanceof Error ? reason.message : "Không thể xử lý yêu cầu lúc này.";
}
