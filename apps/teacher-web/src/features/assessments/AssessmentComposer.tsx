import { useEffect, useId, useState } from "react";
import type { Assessment } from "./api";
import { useAssessmentComposition } from "./useAssessmentComposition";
import { addItem, moveItem, removeItem } from "./composition";
import { QuestionContent } from "../questions/QuestionContent";
import { QuestionTypePreview } from "../questions/QuestionTypePreview";
import { ConceptFilter } from "../questions/ConceptFilter";
import type { CognitiveLevel, EmpiricalDifficulty } from "../questions/api";
const number = new Intl.NumberFormat("vi-VN");
const button = "assessment-button";
export function AssessmentComposer({
  assessment,
  onSaved,
  onDraftCountChange,
}: {
  assessment: Assessment;
  canManage?: boolean;
  onSaved?: () => void;
  onDraftCountChange?: (count: number) => void;
}) {
  const state = useAssessmentComposition(
    assessment.id,
    ["DRAFT", "PUBLISHED"].includes(assessment.status),
    onSaved,
  );
  useEffect(() => {
    if (state.loaded) onDraftCountChange?.(state.items.length);
  }, [state.loaded, state.items.length, onDraftCountChange]);
  const [preview, setPreview] = useState(false);
  const previewId = useId();
  if (state.loading) return <p role="status">Đang tải danh sách câu…</p>;
  const { session, workspaceId } = state;
  if (!session || !workspaceId) return null;
  return (
    <section
      id="assessment-items"
      aria-label="Soạn câu hỏi"
      className="assessment-composer scroll-mt-6"
    >
      <h2 className="text-xl font-bold">Câu hỏi trong đề</h2>
      <div className="composition-totals" aria-live="polite">
        {number.format(state.totals.itemCount)} câu · {number.format(state.totals.totalPoints)} điểm
        · ~{number.format(Math.ceil(state.totals.totalExpectedTimeSeconds / 60))} phút
      </div>
      {state.error && (
        <div role="alert">
          {state.error}{" "}
          {(state.conflict || !state.loaded) && (
            <button className={button} type="button" disabled={state.busy} onClick={state.reload}>
              {state.conflict ? "Tải lại đề" : "Thử lại"}
            </button>
          )}
        </div>
      )}
      {state.notice && <p role="status">{state.notice}</p>}
      <div className="composition-layout">
        <fieldset className="assessment-fields composition-selected" disabled={state.busy}>
          <legend>Danh sách đã chọn</legend>
          {!state.items.length && <p>Chưa có câu hỏi trong đề. Tìm và thêm câu từ ngân hàng.</p>}
          <ol className="grid gap-4">
            {state.items.map((item, index) => (
              <li
                id={`assessment-item-${assessment.id}-${index}`}
                className="border-line scroll-mt-40 rounded-xl border p-4"
                key={item.questionId}
              >
                <h3 className="font-semibold">
                  Câu {index + 1} · v{item.questionVersion}
                </h3>
                {item.latestQuestionVersion > item.questionVersion && (
                  <p>Đã có phiên bản mới v{item.latestQuestionVersion}.</p>
                )}
                {item.question ? (
                  <div className="question-card-content">
                    <QuestionContent
                      session={session}
                      workspaceId={workspaceId}
                      value={item.question.content}
                    />
                  </div>
                ) : (
                  <p>Không thể xem câu này (đã đổi quyền hoặc license).</p>
                )}
                <label>
                  Điểm câu {index + 1}
                  <input
                    className="assessment-input"
                    aria-label={`Điểm câu ${index + 1}`}
                    type="number"
                    min="0.01"
                    max="100"
                    step="0.01"
                    value={Number.isNaN(item.points) ? "" : item.points}
                    disabled={!state.canManage}
                    onChange={(event) =>
                      state.update(
                        state.items.map((row, i) =>
                          i === index ? { ...row, points: event.currentTarget.valueAsNumber } : row,
                        ),
                      )
                    }
                  />
                </label>
                {state.canManage && (
                  <div className="mt-3 flex flex-wrap gap-2">
                    <button
                      type="button"
                      className={button}
                      disabled={index === 0}
                      aria-label={`Đưa câu ${index + 1} lên`}
                      onClick={() => state.update(moveItem(state.items, index, -1))}
                    >
                      ↑
                    </button>
                    <button
                      type="button"
                      className={button}
                      disabled={index === state.items.length - 1}
                      aria-label={`Đưa câu ${index + 1} xuống`}
                      onClick={() => state.update(moveItem(state.items, index, 1))}
                    >
                      ↓
                    </button>
                    <button
                      type="button"
                      className={button}
                      aria-label={`Bỏ câu ${index + 1} khỏi đề`}
                      onClick={() => state.update(removeItem(state.items, index))}
                    >
                      Bỏ
                    </button>
                  </div>
                )}
                {state.rowErrors[index] && <p role="alert">{state.rowErrors[index]}</p>}
              </li>
            ))}
          </ol>
        </fieldset>
        <div className="assessment-actions composition-actions">
          <button
            className={button}
            type="button"
            aria-expanded={preview}
            aria-controls={previewId}
            onClick={() => setPreview((value) => !value)}
          >
            Xem trước đề
          </button>
          {state.canManage && (
            <>
              <button
                className={button}
                type="button"
                disabled={!state.dirty || state.busy}
                onClick={state.reset}
              >
                Hoàn tác
              </button>
              <button
                className={`${button} assessment-button-primary`}
                type="button"
                aria-busy={state.busy}
                disabled={
                  !state.dirty ||
                  state.busy ||
                  state.items.some(
                    (item) =>
                      !Number.isFinite(item.points) ||
                      item.points <= 0 ||
                      item.points > 100 ||
                      Math.abs(item.points * 100 - Math.round(item.points * 100)) > 0.000001,
                  )
                }
                onClick={() => void state.save()}
              >
                {state.busy ? "Đang lưu…" : "Lưu danh sách câu"}
              </button>
            </>
          )}
        </div>
        <fieldset className="assessment-fields composition-search" disabled={state.busy}>
          <legend>Ngân hàng câu hỏi</legend>
          {!state.canSearch ? (
            <p>Bạn không có quyền xem ngân hàng câu hỏi.</p>
          ) : !state.canManage ? (
            <p>Danh sách ở chế độ chỉ đọc.</p>
          ) : (
            <>
              <div className="assessment-grid">
                <ConceptFilter
                  key={workspaceId}
                  session={session}
                  tenantId={workspaceId}
                  value={state.filters.conceptId}
                  onChange={(conceptId) => state.filter({ conceptId })}
                />
                {(
                  [
                    ["query", "Tìm câu hỏi"],
                    ["subject", "Môn học"],
                  ] as const
                ).map(([name, label]) => (
                  <label key={name}>
                    {label}
                    <input
                      className="assessment-input"
                      value={state.filters[name] ?? ""}
                      onChange={(event) => state.filter({ [name]: event.currentTarget.value })}
                    />
                  </label>
                ))}
                <label>
                  Trạng thái sử dụng
                  <select
                    className="assessment-input"
                    value={state.filters.lifecycle ?? "READY"}
                    onChange={(event) =>
                      state.filter({
                        lifecycle: event.currentTarget.value === "APPROVED" ? "APPROVED" : "READY",
                      })
                    }
                  >
                    <option value="READY">Sẵn sàng (câu riêng)</option>
                    <option value="APPROVED">Đã duyệt (câu chia sẻ)</option>
                  </select>
                </label>
                <label>
                  Mức độ nhận thức
                  <select
                    className="assessment-input"
                    value={state.filters.cognitiveLevel ?? ""}
                    onChange={(event) =>
                      state.filter({
                        cognitiveLevel: (event.currentTarget.value as CognitiveLevel) || undefined,
                      })
                    }
                  >
                    <option value="">Tất cả</option>
                    {(["NHAN_BIET", "THONG_HIEU", "VAN_DUNG", "VAN_DUNG_CAO"] as const).map(
                      (value, i) => (
                        <option key={value} value={value}>
                          {["Nhận biết", "Thông hiểu", "Vận dụng", "Vận dụng cao"][i]}
                        </option>
                      ),
                    )}
                  </select>
                </label>
                <label>
                  Độ khó
                  <select
                    className="assessment-input"
                    value={state.filters.difficulty ?? ""}
                    onChange={(event) =>
                      state.filter({
                        difficulty: (event.currentTarget.value as EmpiricalDifficulty) || undefined,
                      })
                    }
                  >
                    <option value="">Tất cả</option>
                    {(["INSUFFICIENT_DATA", "EASY", "MEDIUM", "HARD"] as const).map((value, i) => (
                      <option key={value} value={value}>
                        {["Chưa đủ dữ liệu", "Dễ", "Trung bình", "Khó"][i]}
                      </option>
                    ))}
                  </select>
                </label>
              </div>
              {state.searching && <p role="status">Đang tìm câu hỏi…</p>}
              {state.searchError && (
                <p role="alert">
                  {state.searchError}{" "}
                  <button type="button" className={button} onClick={state.retrySearch}>
                    Thử lại tìm kiếm
                  </button>
                </p>
              )}
              {state.results && !state.results.items.length && (
                <p>Không có câu Sẵn sàng phù hợp bộ lọc.</p>
              )}
              <div className="mt-4 grid gap-4">
                {state.results?.items.map((question) => {
                  const added = state.items.some((item) => item.questionId === question.id);
                  return (
                    <article key={question.id} className="border-line rounded-xl border p-4">
                      <p>
                        {question.subject} ·{" "}
                        {
                          {
                            NHAN_BIET: "Nhận biết",
                            THONG_HIEU: "Thông hiểu",
                            VAN_DUNG: "Vận dụng",
                            VAN_DUNG_CAO: "Vận dụng cao",
                          }[question.cognitiveLevel]
                        }{" "}
                        · v{question.version}{" "}
                        {question.exposure === "USED" && <span>· Đã dùng</span>}
                      </p>
                      <div className="question-card-content">
                        <QuestionContent
                          session={session}
                          workspaceId={workspaceId}
                          value={question.content}
                        />
                      </div>
                      <button
                        className={button}
                        type="button"
                        disabled={added || state.items.length >= 200}
                        onClick={() => state.update(addItem(state.items, question))}
                      >
                        {added ? "Đã thêm" : "Thêm vào đề"}
                      </button>
                    </article>
                  );
                })}
              </div>
              <div className="assessment-actions mt-4">
                <button
                  className={button}
                  type="button"
                  disabled={state.searching || !state.filters.page}
                  onClick={() => state.filter({ page: (state.filters.page ?? 0) - 1 })}
                >
                  Trang trước
                </button>
                <button
                  className={button}
                  type="button"
                  disabled={state.searching || !state.results?.hasNext}
                  onClick={() => state.filter({ page: (state.filters.page ?? 0) + 1 })}
                >
                  Trang sau
                </button>
              </div>
            </>
          )}
        </fieldset>
      </div>
      {preview && (
        <section id={previewId} aria-label="Xem trước đề" className="grid gap-4">
          {state.items.map((item, index) => (
            <div key={item.questionId}>
              <h3 className="font-bold">
                Câu {index + 1} ({number.format(item.points)} điểm)
              </h3>
              {item.question ? (
                <QuestionTypePreview
                  session={session}
                  workspaceId={workspaceId}
                  draft={{
                    ...item.question,
                    answerItems: item.question.options.map((option) => ({
                      ...option,
                      correct: false,
                    })),
                  }}
                />
              ) : (
                <p>Không thể xem câu này (đã đổi quyền hoặc license).</p>
              )}
            </div>
          ))}
        </section>
      )}
    </section>
  );
}
