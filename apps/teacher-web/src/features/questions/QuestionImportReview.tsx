import { useCallback, useEffect, useState, type ComponentType } from "react";
import type { LoginSession } from "@teachmate/auth";
import { QuestionContent } from "./QuestionContent";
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
  saveDisabled?: boolean;
};
type Filter = "all" | "unresolved" | "ready" | "VERIFIED" | "DISCARDED";
export function QuestionImportReview({
  baseUrl,
  session,
  workspaceId,
  Editor,
  onSaved,
}: {
  baseUrl: string;
  session: LoginSession;
  workspaceId: string;
  Editor: ComponentType<ImportEditorProps>;
  onSaved: () => void;
}) {
  const [batches, setBatches] = useState<QuestionImport[]>([]);
  const [batchId, setBatchId] = useState<string | null>(() =>
    new URLSearchParams(window.location.search).get("importId"),
  );
  const [active, setActive] = useState<number | null>(null);
  const [verified, setVerified] = useState<ImportField[]>([]);
  const [allowDuplicate, setAllowDuplicate] = useState(false);
  const [selected, setSelected] = useState<number[]>([]);
  const [filter, setFilter] = useState<Filter>("all");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [uploads, setUploads] = useState<string[]>([]);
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
  const refresh = useCallback(async () => {
    const items = await listQuestionImports(baseUrl, session, workspaceId, undefined, page);
    setBatches((old) => [...items, ...old.filter((item) => !items.some((b) => b.id === item.id))]);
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
    setActive(null);
    setSelected([]);
    setResults([]);
    setError("");
    const params = new URLSearchParams(window.location.search);
    params.set("importId", id);
    window.history.replaceState(null, "", `${window.location.pathname}?${params}`);
  }
  async function action(task: () => Promise<void>) {
    setBusy(true);
    setError("");
    try {
      await task();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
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
      outcomes.map(
        (r, i) => `${files[i].name}: ${r.status === "fulfilled" ? "Đã nhận" : messageOf(r.reason)}`,
      ),
    );
    const first = outcomes.find((r) => r.status === "fulfilled");
    if (first?.status === "fulfilled") selectBatch(first.value.id);
    setBusy(false);
  }
  async function save(question: SaveQuestionInput) {
    if (!batch || active === null) return;
    await action(async () => {
      await verifyImportedQuestion(
        baseUrl,
        session,
        workspaceId,
        batch.id,
        active,
        question,
        verified,
        allowDuplicate,
      );
      put(await getQuestionImport(baseUrl, session, workspaceId, batch.id));
      setActive(null);
      onSaved();
    });
  }
  const candidate = active === null ? null : batch?.candidates[active];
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
  const ready = selected.filter((i) => {
    const q = batch?.candidates[i];
    return q?.status === "PENDING" && q.unresolved.length === 0 && q.duplicateOf === null;
  });
  return (
    <section
      className="border-line mt-6 rounded-2xl border p-5"
      aria-label="Nhập câu hỏi từ tài liệu"
    >
      <h2 className="text-xl font-bold">Nhập câu hỏi từ Word</h2>
      <p className="text-muted mt-2">
        Tải tối đa 20 tệp DOCX, mỗi tệp 10 MB và 100 câu. Mọi câu hỏi được giữ riêng để giáo viên
        duyệt trước khi lưu nháp.
      </p>
      <label className="mt-4 block">
        Tài liệu Word
        <input
          type="file"
          accept=".docx"
          multiple
          disabled={busy}
          className="mt-2 block w-full"
          onChange={(e) => {
            const files = Array.from(e.target.files ?? []);
            e.target.value = "";
            if (files.length) void upload(files);
          }}
        />
      </label>
      {busy && <p role="status">Đang xử lý…</p>}
      {error && (
        <p role="alert" className="mt-3 text-red-700">
          {error}
        </p>
      )}
      {uploads.length > 0 && (
        <ul aria-label="Kết quả tải tệp">
          {uploads.map((s, i) => (
            <li key={i}>{s}</li>
          ))}
        </ul>
      )}
      <ul aria-label="Danh sách bản nhập" className="mt-4 space-y-2">
        {batches.map((b) => (
          <li key={b.id}>
            <button
              type="button"
              disabled={busy}
              aria-pressed={b.id === batchId}
              className="text-brand cursor-pointer underline"
              onClick={() => selectBatch(b.id)}
            >
              {b.fileName} · {statuses[b.status]}
            </button>
          </li>
        ))}
      </ul>
      {batches.length >= 20 && (
        <button type="button" disabled={busy} onClick={() => setPage((p) => p + 1)}>
          Xem thêm bản nhập
        </button>
      )}
      {batch && (
        <>
          <p className="text-muted mt-4">
            {batch.fileName} · {statuses[batch.status]} · {batch.candidates.length} câu ·{" "}
            {batch.pageCount ?? "?"} trang (ước lượng)
          </p>
          <button
            type="button"
            disabled={busy}
            className="text-brand mt-3 cursor-pointer underline"
            onClick={() =>
              void action(async () => {
                const blob = await downloadImportSource(baseUrl, session, workspaceId, batch.id);
                const url = URL.createObjectURL(blob);
                const link = document.createElement("a");
                link.href = url;
                link.download = batch.fileName;
                link.click();
                setTimeout(() => URL.revokeObjectURL(url), 1000);
              })
            }
          >
            Tải tài liệu gốc để đối chiếu
          </button>
          {batch.status === "FAILED" && (
            <div role="alert">
              <p>{errors[batch.errorCode ?? "INTERNAL"] ?? errors.INTERNAL}</p>
              <button
                type="button"
                disabled={busy || batch.manualRetries >= 3}
                onClick={() =>
                  void action(async () =>
                    put(await retryQuestionImport(baseUrl, session, workspaceId, batch.id)),
                  )
                }
              >
                Thử lại ({batch.manualRetries}/3)
              </button>
            </div>
          )}
          {batch.candidates.length > 0 && (
            <>
              <label className="mt-4 block">
                Lọc câu
                <select
                  aria-label="Lọc câu"
                  value={filter}
                  onChange={(e) => setFilter(e.target.value as Filter)}
                >
                  <option value="all">Tất cả</option>
                  <option value="unresolved">Còn unresolved</option>
                  <option value="ready">Sẵn sàng</option>
                  <option value="VERIFIED">Đã xác minh</option>
                  <option value="DISCARDED">Đã loại</option>
                </select>
              </label>
              <fieldset
                disabled={busy}
                className="border-line mt-4 space-y-3 rounded-xl border p-3"
              >
                <legend>Gán phân loại cho {selected.length} câu được chọn</legend>
                <label>
                  Môn học
                  <select
                    aria-label="Môn học hàng loạt"
                    value={subject}
                    onChange={(e) => setSubject(e.target.value)}
                  >
                    <option value="">Chọn môn</option>
                    <option value="toan-12">Toán 12</option>
                    <option value="sinh-12">Sinh học 12</option>
                  </select>
                </label>
                <label>
                  Mức nhận thức
                  <select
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
                <label>
                  Concept (phân cách bằng dấu phẩy)
                  <input
                    aria-label="Concept hàng loạt"
                    value={concepts}
                    onChange={(e) => setConcepts(e.target.value)}
                  />
                </label>
                <button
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
                    })
                  }
                >
                  Gán taxonomy
                </button>
                <button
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
                      put(await getQuestionImport(baseUrl, session, workspaceId, batch.id));
                      onSaved();
                    })
                  }
                >
                  Xác minh {ready.length} câu sẵn sàng
                </button>
              </fieldset>
              <ul aria-label="Kết quả xác minh hàng loạt">
                {results.map((r) => (
                  <li key={r.index}>
                    Câu {r.index + 1}: {resultNames[r.result]}
                  </li>
                ))}
              </ul>
              <ol className="mt-4 space-y-2">
                {batch.candidates.map((q, index) => {
                  const show =
                    filter === "all" ||
                    (filter === "unresolved" &&
                      q.status === "PENDING" &&
                      q.unresolved.length > 0) ||
                    (filter === "ready" &&
                      q.status === "PENDING" &&
                      q.unresolved.length === 0 &&
                      !q.duplicateOf) ||
                    filter === q.status;
                  if (!show) return null;
                  return (
                    <li key={index} className="border-line rounded-xl border p-3">
                      <label>
                        <input
                          type="checkbox"
                          aria-label={`Chọn câu ${index + 1}`}
                          disabled={busy || q.status !== "PENDING"}
                          checked={selected.includes(index)}
                          onChange={(e) =>
                            setSelected((old) =>
                              e.target.checked ? [...old, index] : old.filter((i) => i !== index),
                            )
                          }
                        />{" "}
                        Câu {index + 1} {q.section && <span>· Phần {q.section}</span>} ·{" "}
                        {q.pageStart == null || q.pageEnd == null
                          ? "Chưa xác định vị trí trang"
                          : `Trang ${q.pageStart}–${q.pageEnd} (ước lượng)`}
                      </label>
                      <QuestionContent
                        value={q.content}
                        session={session}
                        workspaceId={workspaceId}
                      />
                      <p className="text-muted text-sm">
                        {q.status === "VERIFIED"
                          ? "Đã xác minh và lưu"
                          : q.status === "DISCARDED"
                            ? "Đã loại"
                            : `${q.unresolved.length} trường cần xử lý`}
                        {q.duplicateOf ? " · Có nội dung trùng" : ""}
                      </p>
                      {q.status === "PENDING" && (
                        <>
                          <button
                            type="button"
                            disabled={busy}
                            className="text-brand mt-2 cursor-pointer underline"
                            onClick={() => {
                              setActive(index);
                              setVerified([]);
                              setAllowDuplicate(false);
                              setError("");
                            }}
                          >
                            Duyệt câu {index + 1}
                          </button>
                          <button
                            type="button"
                            disabled={busy}
                            className="ml-4 cursor-pointer underline"
                            onClick={() =>
                              void action(async () => {
                                put(
                                  await discardImportedQuestion(
                                    baseUrl,
                                    session,
                                    workspaceId,
                                    batch.id,
                                    index,
                                  ),
                                );
                                if (active === index) setActive(null);
                                setSelected((old) => old.filter((i) => i !== index));
                              })
                            }
                          >
                            Loại câu {index + 1}
                          </button>
                        </>
                      )}
                    </li>
                  );
                })}
              </ol>
            </>
          )}
        </>
      )}
      {candidate && (
        <div className="border-line mt-5 border-t pt-4">
          <h3 className="font-bold">Xác minh từng trường sau khi chỉnh sửa</h3>
          {importFields.map((field) => (
            <label key={field} className="mt-3 flex items-center gap-3">
              <input
                type="checkbox"
                disabled={busy}
                checked={verified.includes(field)}
                onChange={(e) =>
                  setVerified((old) =>
                    e.target.checked ? [...old, field] : old.filter((f) => f !== field),
                  )
                }
              />
              <span>
                {fieldNames[field]} · {Math.round(candidate.confidence[field] * 100)}% ·{" "}
                {candidate.unresolved.includes(field) ? "Cần xử lý" : "Đề xuất, chưa xác minh"}
              </span>
            </label>
          ))}
          {candidate.gradingGuide && (
            <details>
              <summary>Lời giải trong tài liệu</summary>
              <QuestionContent
                value={candidate.gradingGuide}
                session={session}
                workspaceId={workspaceId}
              />
            </details>
          )}
          <label className="mt-4 flex items-center gap-3">
            <input
              type="checkbox"
              disabled={busy}
              checked={allowDuplicate}
              onChange={(e) => setAllowDuplicate(e.target.checked)}
            />
            Tôi xác nhận giữ bản trùng nếu được phát hiện
          </label>
          <Editor
            key={`${batch?.id}:${active}`}
            initial={initial}
            importReview
            saving={busy}
            saveDisabled={verified.length !== importFields.length}
            onCancel={() => setActive(null)}
            onSave={save}
          />
        </div>
      )}
    </section>
  );
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể xử lý tài liệu.";
}
