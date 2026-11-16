import { useId, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ConfirmDialog } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import type {
  Assessment,
  BlueprintCell,
  BlueprintConcept,
  BlueprintCoverageCell,
  BlueprintGeneration,
  BlueprintLevel,
} from "./api";
import { useAssessmentBlueprint } from "./useAssessmentBlueprint";
import {
  blueprintTotals,
  cognitiveLevelLabels,
  cognitiveLevels,
  levelTotals,
  matrixRows,
  orderCells,
  shortfallMessages,
  validateCells,
} from "./blueprint";
import {
  useConceptOptions,
  type ConceptSource,
  type ConceptOption,
} from "../questions/useConceptOptions";
import { plain } from "../curriculum/searchText";
import { InfoTip } from "./ui/InfoTip";
import {
  IconAlert,
  IconCheck,
  IconDice,
  IconGrid,
  IconPlus,
  IconSave,
  IconSparkles,
  IconUndo,
  IconX,
} from "./ui/icons";
import blueprintEmptyImage from "./assets/blueprint-empty.png";
import blueprintShortfallImage from "./assets/blueprint-shortfall.png";

const number = new Intl.NumberFormat("vi-VN");
const missingConcept = "Khái niệm không còn hiển thị";

export function AssessmentBlueprint({
  assessment,
  onApplied,
  itemsRevision = 0,
  draftItemCount,
}: {
  assessment: Assessment;
  onApplied: () => void;
  itemsRevision?: number;
  draftItemCount?: number;
}) {
  const state = useAssessmentBlueprint(assessment.id, assessment.status, onApplied, itemsRevision);
  const [confirm, setConfirm] = useState(false);
  const [addError, setAddError] = useState("");
  const pointsId = useId();
  const seedId = useId();
  const totals = blueprintTotals(state.cells);
  const latest = state.server?.latestGeneration;
  const currentItemCount = draftItemCount ?? state.itemCount;
  const disabled = Boolean(state.busy);
  function commit(next: BlueprintCell[]) {
    state.update(orderCells(next));
  }
  function add(
    conceptId: string,
    concept: BlueprintConcept | null,
    cognitiveLevel: BlueprintLevel,
    questionCount: number,
  ) {
    const next: BlueprintCell[] = [
      ...state.cells,
      {
        position: state.cells.length + 1,
        conceptId,
        concept,
        cognitiveLevel,
        questionCount,
        availableCount: null,
      },
    ];
    const errors = validateCells(next);
    if (Object.keys(errors).length) {
      setAddError(Object.values(errors)[0]);
      return;
    }
    setAddError("");
    commit(next);
  }
  const rowErrorMessages = [...new Set(Object.values(state.rowErrors))];
  return (
    <fieldset id="assessment-blueprint" className="assessment-fields blueprint min-w-0 scroll-mt-6">
      <legend>
        <span className="blueprint-legend">
          <IconGrid className="text-brand size-4" />
          Ma trận đề
          <InfoTip label="Giải thích ma trận đề">
            Mỗi ô là một cặp khái niệm × mức độ nhận thức kèm số câu cần lấy. Hệ thống chọn câu từ
            ngân hàng theo thứ tự ô trên lưới: từ trên xuống, từ trái sang phải.
          </InfoTip>
        </span>
      </legend>
      {state.loading ? (
        <p role="status" className="blueprint-callout">
          Đang tải ma trận…
        </p>
      ) : (
        <>
          {state.error && (
            <div role="alert" className="blueprint-callout blueprint-callout-danger">
              <IconAlert />
              <p className="min-w-0 flex-1">{state.error}</p>
              <button
                type="button"
                className="assessment-button"
                disabled={disabled}
                onClick={state.reload}
              >
                {state.conflict ? "Tải lại ma trận" : "Thử lại"}
              </button>
            </div>
          )}
          {state.notice && (
            <p role="status" className="blueprint-callout blueprint-callout-success">
              <IconCheck />
              {state.notice}
            </p>
          )}
          {!state.server ? null : (
            <>
              {state.canManage && state.session && state.workspaceId && (
                <CellChooser
                  session={state.session}
                  workspaceId={state.workspaceId}
                  disabled={disabled}
                  onAdd={(concept: ConceptOption, level, count) =>
                    add(concept.conceptId, concept, level, count)
                  }
                />
              )}
              {addError && (
                <p role="alert" className="blueprint-callout blueprint-callout-danger">
                  <IconAlert />
                  {addError}
                </p>
              )}
              {!state.cells.length ? (
                <div className="blueprint-empty">
                  <img src={blueprintEmptyImage} alt="" width={480} height={307} />
                  <p className="font-semibold">
                    Chưa có ma trận. Thêm khái niệm và mức độ để bắt đầu.
                  </p>
                </div>
              ) : (
                <>
                  <div className="blueprint-summary" aria-live="polite">
                    <span>
                      <strong>{totals.cellCount}</strong> ô
                    </span>
                    <span>
                      <strong>{totals.questionCount || 0}</strong> câu
                    </span>
                    <span>
                      Tổng điểm:{" "}
                      <strong>{number.format(totals.questionCount * state.points || 0)}</strong>
                    </span>
                  </div>
                  <BlueprintMatrix
                    cells={state.cells}
                    canManage={state.canManage}
                    disabled={disabled}
                    rowErrors={state.rowErrors}
                    onChange={commit}
                    onAdd={(cell, level) => add(cell.conceptId, cell.concept, level, 1)}
                  />
                  {rowErrorMessages.length > 0 && (
                    <ul className="grid gap-1 text-sm">
                      {rowErrorMessages.map((message) => (
                        <li key={message} role="alert">
                          {message}
                        </li>
                      ))}
                    </ul>
                  )}
                </>
              )}
              {state.canManage ? (
                <>
                  <div className="assessment-grid">
                    <div className="blueprint-field">
                      <span className="blueprint-field-label">
                        <label htmlFor={pointsId}>Điểm mỗi câu</label>
                        <InfoTip label="Giải thích điểm mỗi câu">
                          Áp dụng cho mọi câu được sinh. Sau khi sinh, bạn vẫn chỉnh được điểm từng
                          câu trong danh sách câu.
                        </InfoTip>
                      </span>
                      <input
                        id={pointsId}
                        className="assessment-input"
                        type="number"
                        min={0.01}
                        max={100}
                        step={0.01}
                        value={Number.isNaN(state.points) ? "" : state.points}
                        disabled={disabled}
                        onChange={(e) => state.changePoints(e.target.valueAsNumber)}
                      />
                    </div>
                    <div className="blueprint-field">
                      <span className="blueprint-field-label">
                        <label htmlFor={seedId}>Seed (tùy chọn)</label>
                        <InfoTip label="Giải thích seed">
                          Cùng ma trận, cùng ngân hàng câu hỏi và cùng seed sẽ cho ra cùng một đề.
                          Để trống để hệ thống chọn ngẫu nhiên.
                        </InfoTip>
                      </span>
                      <input
                        id={seedId}
                        className="assessment-input"
                        type="number"
                        min={0}
                        max={Number.MAX_SAFE_INTEGER}
                        step={1}
                        placeholder="Ngẫu nhiên"
                        value={state.seed}
                        disabled={disabled}
                        onChange={(e) => state.setSeed(e.target.value)}
                      />
                    </div>
                  </div>
                  {(state.dirty || !state.canReadContent) && (
                    <div className="grid gap-2">
                      {state.dirty && (
                        <p className="blueprint-callout blueprint-callout-warning">
                          <IconAlert />
                          Lưu ma trận trước khi sinh đề
                        </p>
                      )}
                      {!state.canReadContent && (
                        <p className="blueprint-callout blueprint-callout-warning">
                          <IconAlert />
                          Bạn cần quyền xem ngân hàng câu hỏi để sinh đề.
                        </p>
                      )}
                    </div>
                  )}
                  <div className="assessment-actions">
                    <button
                      type="button"
                      className="assessment-button blueprint-button"
                      disabled={disabled || !state.dirty}
                      onClick={state.reset}
                    >
                      <IconUndo />
                      Hoàn tác
                    </button>
                    <button
                      type="button"
                      className="assessment-button blueprint-button"
                      aria-busy={state.busy === "save"}
                      disabled={disabled || !state.dirty}
                      onClick={() => void state.save()}
                    >
                      <IconSave />
                      {state.busy === "save" ? "Đang lưu…" : "Lưu ma trận"}
                    </button>
                    <button
                      type="button"
                      className="assessment-button assessment-button-primary blueprint-button"
                      aria-busy={state.busy === "generate"}
                      disabled={disabled || !state.canGenerate}
                      onClick={() => {
                        if ((state.server?.itemsVersion ?? 0) > 0 || currentItemCount > 0)
                          setConfirm(true);
                        else void state.generate();
                      }}
                    >
                      <IconSparkles />
                      {state.busy === "generate" ? "Đang sinh đề…" : "Sinh đề"}
                    </button>
                  </div>
                </>
              ) : (
                <p className="text-sm font-semibold">Điểm mỗi câu: {state.points}</p>
              )}
              {latest && (
                <Coverage
                  latest={latest}
                  blueprintVersion={state.server.blueprintVersion}
                  itemsVersion={state.server.itemsVersion}
                  canManage={state.canManage}
                  disabled={disabled}
                  onReuseSeed={() => state.setSeed(String(latest.seed))}
                />
              )}
            </>
          )}
        </>
      )}
      <AnimatePresence>
        {confirm && (
          <ConfirmDialog
            title="Thay danh sách câu hỏi?"
            description={`Sinh đề sẽ thay toàn bộ ${currentItemCount} câu hiện tại; thay đổi chưa lưu ở danh sách câu sẽ mất.`}
            confirmLabel="Sinh đề"
            onCancel={() => setConfirm(false)}
            onConfirm={() => {
              setConfirm(false);
              void state.generate();
            }}
          />
        )}
      </AnimatePresence>
    </fieldset>
  );
}

function BlueprintMatrix({
  cells,
  canManage,
  disabled,
  rowErrors,
  onChange,
  onAdd,
}: {
  cells: BlueprintCell[];
  canManage: boolean;
  disabled: boolean;
  rowErrors: Record<number, string>;
  onChange: (cells: BlueprintCell[]) => void;
  onAdd: (cell: BlueprintCell, level: BlueprintLevel) => void;
}) {
  const rows = matrixRows(cells);
  const columnTotals = levelTotals(cells);
  const grandTotal = blueprintTotals(cells).questionCount || 0;
  return (
    <div className="matrix-wrap">
      <table className="matrix" aria-label="Các ô ma trận">
        <thead>
          <tr>
            <th scope="col" className="matrix-concept">
              <span className="inline-flex items-center gap-1">
                Khái niệm
                <InfoTip label="Giải thích số câu có sẵn">
                  Số nhỏ dưới mỗi ô là số câu đang có trong ngân hàng cho ô đó. Màu vàng nghĩa là
                  ngân hàng chưa đủ số câu yêu cầu.
                </InfoTip>
              </span>
            </th>
            {cognitiveLevels.map((level) => (
              <th key={level} scope="col">
                {cognitiveLevelLabels[level]}
              </th>
            ))}
            <th scope="col">Tổng</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => {
            const first = Object.values(row.cells)[0]!.cell;
            const name = first.concept?.name ?? missingConcept;
            return (
              <tr key={row.conceptId}>
                <th scope="row" className="matrix-concept">
                  <div className="flex items-start gap-2">
                    <div className="min-w-0 flex-1">
                      <span className="block break-words font-semibold">{name}</span>
                      <span className="text-muted block break-words text-xs font-normal">
                        {[first.concept?.chapterName, first.concept?.lessonName]
                          .filter(Boolean)
                          .join(" › ")}
                      </span>
                    </div>
                    {canManage && (
                      <button
                        type="button"
                        className="matrix-icon-button"
                        aria-label={`Gỡ khái niệm ${name}`}
                        title="Gỡ cả hàng"
                        disabled={disabled}
                        onClick={() => onChange(cells.filter((c) => c.conceptId !== row.conceptId))}
                      >
                        <IconX className="size-3.5" />
                      </button>
                    )}
                  </div>
                </th>
                {cognitiveLevels.map((level) => {
                  const entry = row.cells[level];
                  const levelLabel = cognitiveLevelLabels[level];
                  if (!entry)
                    return (
                      <td key={level} className="matrix-cell">
                        {canManage ? (
                          <button
                            type="button"
                            className="matrix-add"
                            aria-label={`Thêm ${name} – ${levelLabel}`}
                            disabled={disabled}
                            onClick={() => onAdd(first, level)}
                          >
                            <IconPlus className="size-4" />
                          </button>
                        ) : (
                          <span className="text-muted" aria-label="Không có">
                            –
                          </span>
                        )}
                      </td>
                    );
                  const { cell, index } = entry;
                  const short =
                    cell.availableCount !== null &&
                    Number.isFinite(cell.questionCount) &&
                    cell.availableCount < cell.questionCount;
                  return (
                    <td
                      key={level}
                      data-cell=""
                      className={[
                        "matrix-cell matrix-cell-filled",
                        short && "is-short",
                        rowErrors[index] && "has-error",
                      ]
                        .filter(Boolean)
                        .join(" ")}
                    >
                      <div className="matrix-cell-box">
                        {canManage ? (
                          <input
                            className="matrix-count"
                            aria-label={`Số câu – ${cell.concept?.name ?? "Khái niệm"} – ${levelLabel}`}
                            aria-invalid={rowErrors[index] ? true : undefined}
                            type="number"
                            min={1}
                            max={200}
                            step={1}
                            value={Number.isNaN(cell.questionCount) ? "" : cell.questionCount}
                            disabled={disabled}
                            onChange={(e) =>
                              onChange(
                                cells.map((c, i) =>
                                  i === index ? { ...c, questionCount: e.target.valueAsNumber } : c,
                                ),
                              )
                            }
                          />
                        ) : (
                          <span className="matrix-count-readonly">{cell.questionCount}</span>
                        )}
                        {canManage && (
                          <button
                            type="button"
                            className="matrix-icon-button matrix-remove"
                            aria-label={`Gỡ ${cell.concept?.name ?? "khái niệm"} – ${levelLabel}`}
                            disabled={disabled}
                            onClick={() => onChange(cells.filter((_, i) => i !== index))}
                          >
                            <IconX className="size-3" />
                          </button>
                        )}
                      </div>
                      <span
                        className="matrix-available"
                        title={
                          cell.availableCount === null
                            ? "Không xem được ngân hàng"
                            : `Có sẵn ${cell.availableCount} câu trong ngân hàng`
                        }
                      >
                        {short && <IconAlert className="size-3" />}
                        {cell.availableCount === null
                          ? "Không xem được"
                          : `có ${cell.availableCount}`}
                      </span>
                    </td>
                  );
                })}
                <td className="matrix-total">{row.total}</td>
              </tr>
            );
          })}
        </tbody>
        <tfoot>
          <tr>
            <th scope="row" className="matrix-concept">
              Tổng
            </th>
            {cognitiveLevels.map((level) => (
              <td key={level}>{columnTotals[level] || "–"}</td>
            ))}
            <td className="matrix-total">{grandTotal}</td>
          </tr>
        </tfoot>
      </table>
    </div>
  );
}

function Coverage({
  latest,
  blueprintVersion,
  itemsVersion,
  canManage,
  disabled,
  onReuseSeed,
}: {
  latest: BlueprintGeneration;
  blueprintVersion: number;
  itemsVersion: number;
  canManage: boolean;
  disabled: boolean;
  onReuseSeed: () => void;
}) {
  const applied = latest.status === "APPLIED";
  const shortCells = latest.cells.filter((cell) => cell.shortfall > 0).length;
  return (
    <section aria-label="Độ phủ lần sinh gần nhất" className="blueprint-coverage">
      <h3 className="inline-flex items-center gap-1 text-base font-semibold">
        Độ phủ lần sinh gần nhất
        <InfoTip label="Giải thích độ phủ">
          Có sẵn đếm riêng từng ô; câu thuộc nhiều khái niệm chỉ được chọn một lần theo thứ tự ô.
        </InfoTip>
      </h3>
      {applied ? (
        <p role="status" className="blueprint-callout blueprint-callout-success">
          <IconCheck />
          Đủ độ phủ — đã cập nhật danh sách câu
        </p>
      ) : (
        <div className="blueprint-shortfall">
          <img src={blueprintShortfallImage} alt="" width={320} height={348} />
          <div className="grid min-w-0 gap-1">
            <p role="status" className="font-semibold">
              Ngân hàng chưa đủ câu — danh sách câu chưa thay đổi
            </p>
            <p className="text-sm">
              Thiếu {latest.shortfall} câu ở {shortCells} ô. Bổ sung câu vào ngân hàng hoặc giảm số
              câu rồi sinh lại.
            </p>
            <ul className="grid gap-0.5 text-sm">
              {shortfallMessages(latest).map((message) => (
                <li key={message} role="alert">
                  {message}
                </li>
              ))}
            </ul>
          </div>
        </div>
      )}
      {latest.blueprintVersion !== blueprintVersion && (
        <p className="blueprint-callout blueprint-callout-warning">
          <IconAlert />
          Ma trận đã thay đổi sau lần sinh này; vui lòng sinh lại để cập nhật độ phủ.
        </p>
      )}
      {(applied ? latest.resultItemsVersion : latest.baseItemsVersion) !== itemsVersion && (
        <p className="blueprint-callout blueprint-callout-warning">
          <IconAlert />
          Danh sách câu đã được chỉnh sau lần sinh này; độ phủ có thể không còn đúng.
        </p>
      )}
      <ul className="coverage-list" aria-label="Độ phủ theo khái niệm và mức độ">
        {latest.cells.map((cell) => (
          <CoverageRow key={cell.position} cell={cell} />
        ))}
      </ul>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-muted break-words text-xs">
          Seed: {latest.seed} · Phiên bản ma trận: {latest.blueprintVersion} ·{" "}
          {new Intl.DateTimeFormat("vi-VN", {
            dateStyle: "short",
            timeStyle: "short",
            timeZone: "Asia/Ho_Chi_Minh",
          }).format(new Date(latest.generatedAt))}
        </p>
        {canManage && (
          <button
            type="button"
            className="assessment-button blueprint-button"
            disabled={disabled}
            onClick={onReuseSeed}
          >
            <IconDice />
            Dùng lại seed này
          </button>
        )}
      </div>
    </section>
  );
}

function CoverageRow({ cell }: { cell: BlueprintCoverageCell }) {
  const name = cell.concept?.name ?? missingConcept;
  const level = cognitiveLevelLabels[cell.cognitiveLevel];
  const percent = cell.requested ? Math.min(100, (cell.selected / cell.requested) * 100) : 0;
  const short = cell.shortfall > 0;
  return (
    <li className="coverage-row">
      <div className="coverage-head">
        <span className="min-w-0 break-words">
          <span className="font-semibold">{name}</span>{" "}
          <span className="blueprint-chip blueprint-chip-brand">{level}</span>
        </span>
        <span className={short ? "coverage-count blueprint-short" : "coverage-count"}>
          {cell.selected}/{cell.requested}
        </span>
      </div>
      <div
        className="coverage-bar"
        role="progressbar"
        aria-label={`Độ phủ ${name} — ${level}`}
        aria-valuemin={0}
        aria-valuemax={cell.requested}
        aria-valuenow={cell.selected}
      >
        <span className={short ? "is-short" : undefined} style={{ width: `${percent}%` }} />
      </div>
      <p className="text-muted text-xs">
        Có sẵn {cell.available}
        {short && <strong className="blueprint-short"> · Thiếu {cell.shortfall}</strong>}
      </p>
    </li>
  );
}

function CellChooser({
  session,
  workspaceId,
  disabled,
  onAdd,
}: {
  session: LoginSession;
  workspaceId: string;
  disabled: boolean;
  onAdd: (concept: ConceptOption, level: BlueprintLevel, count: number) => void;
}) {
  const [source, setSource] = useState<ConceptSource>("WORKSPACE");
  const [subject, setSubject] = useState("");
  const [search, setSearch] = useState("");
  const [conceptId, setConceptId] = useState("");
  const [level, setLevel] = useState<BlueprintLevel>("NHAN_BIET");
  const [count, setCount] = useState(1);
  const options = useConceptOptions(session, workspaceId, source, subject);
  const filtered = options.options.filter((option) =>
    plain(`${option.name} ${option.lessonName}`).includes(plain(search)),
  );
  return (
    <div className="blueprint-chooser">
      <h3 className="inline-flex items-center gap-2 text-sm font-semibold">
        <IconPlus className="text-brand size-4" />
        Thêm khái niệm vào ma trận
      </h3>
      <div className="assessment-grid blueprint-chooser-grid">
        <label>
          Nguồn khái niệm
          <select
            className="assessment-input"
            value={source}
            disabled={disabled}
            onChange={(e) => {
              setSource(e.target.value as ConceptSource);
              setSubject("");
              setConceptId("");
            }}
          >
            <option value="WORKSPACE">Chương trình của tôi</option>
            <option value="PLATFORM">Chương trình chuẩn</option>
          </select>
        </label>
        <label>
          Môn trong chương trình
          <select
            className="assessment-input"
            value={options.selectedSubjectId ?? ""}
            disabled={disabled || !options.subjects.length}
            onChange={(e) => {
              setSubject(e.target.value);
              setConceptId("");
            }}
          >
            {!options.subjects.length && <option value="">Chưa có môn</option>}
            {options.subjects.map((subject) => (
              <option key={subject.id} value={subject.id}>
                {subject.name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Tìm khái niệm
          <input
            className="assessment-input"
            type="search"
            value={search}
            disabled={disabled}
            placeholder="Nhập tên khái niệm hoặc bài học"
            onChange={(e) => setSearch(e.target.value)}
          />
        </label>
        <label>
          Khái niệm
          <select
            className="assessment-input"
            value={conceptId}
            disabled={disabled || options.loading || Boolean(options.error)}
            onChange={(e) => setConceptId(e.target.value)}
          >
            <option value="">Chọn khái niệm</option>
            {filtered.map((concept) => (
              <option key={concept.conceptId} value={concept.conceptId}>
                {concept.name} — {concept.chapterName} › {concept.lessonName}
              </option>
            ))}
          </select>
        </label>
        <label>
          Mức độ nhận thức
          <select
            className="assessment-input"
            value={level}
            disabled={disabled}
            onChange={(e) => setLevel(e.target.value as BlueprintLevel)}
          >
            {Object.entries(cognitiveLevelLabels).map(([key, label]) => (
              <option key={key} value={key}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label>
          Số câu
          <input
            className="assessment-input"
            type="number"
            min={1}
            max={200}
            step={1}
            value={Number.isNaN(count) ? "" : count}
            disabled={disabled}
            onChange={(e) => setCount(e.target.valueAsNumber)}
          />
        </label>
      </div>
      {options.loading && (
        <p role="status" className="text-muted text-sm">
          Đang tải khái niệm…
        </p>
      )}
      {options.error && (
        <div role="alert" className="blueprint-callout blueprint-callout-danger">
          <span className="min-w-0 flex-1">{options.error.message}</span>
          {options.error.canRetry && (
            <button type="button" className="assessment-button" onClick={options.retry}>
              Thử lại
            </button>
          )}
        </div>
      )}
      {!options.loading && !options.error && !options.options.length && (
        <p className="text-muted text-sm">
          Chưa có khái niệm. Hãy chuẩn bị nội dung trong Chương trình.
        </p>
      )}
      <div className="flex justify-end">
        <button
          type="button"
          className="assessment-button blueprint-button"
          disabled={disabled || !options.options.some((option) => option.conceptId === conceptId)}
          onClick={() => {
            const concept = options.options.find((option) => option.conceptId === conceptId);
            if (concept) onAdd(concept, level, count);
          }}
        >
          <IconPlus />
          Thêm vào ma trận
        </button>
      </div>
    </div>
  );
}
