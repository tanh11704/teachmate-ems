import { AssessmentPublishBar } from "./AssessmentPublishBar";
import { AssessmentPublishPanel } from "./AssessmentPublishPanel";
import { AssessmentAssignPanel } from "../assignments/AssessmentAssignPanel";
import { useAssessmentPublication } from "./useAssessmentPublication";
import { AssessmentBlueprint } from "./AssessmentBlueprint";
import { AssessmentComposer } from "./AssessmentComposer";
import { toVietnamTime, type AssessmentType, type PolicyWarning } from "./api";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { canReadItemAnalysis } from "./access";
import { itemAnalysisPath } from "./itemAnalysis";
import { IconGrid } from "./ui/icons";
import { type RepetitionPolicy, type RepetitionMode } from "./api";
import {
  availabilityLabels,
  detailLevelLabels,
  releaseModeLabels,
  warningLabels,
  typeLabels,
  repetitionModeLabels,
} from "./policyLabels";
import { typeDefaults } from "./policyPresets";
import { useAssessmentPolicies } from "./useAssessmentPolicies";

const inputClass = "assessment-input";
const buttonClass = "assessment-button";
const uuid = /^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i;

export function AssessmentPolicies() {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const [searchParams] = useSearchParams();
  const [initialSelection] = useState(searchParams);
  const linkedAssessment = initialSelection.get("assessmentId");
  const initialAssessmentId =
    linkedAssessment && uuid.test(linkedAssessment) ? linkedAssessment.toLowerCase() : null;
  const [itemsRevision, setItemsRevision] = useState(0);
  const [metadataRevision, setMetadataRevision] = useState(0);
  const [draftItems, setDraftItems] = useState<{ id: string; count: number } | null>(null);
  const {
    canRead,
    canManage,
    items,
    selected,
    selectedType,
    changeType,
    unlimitedDuration,
    setUnlimitedDuration,
    loading,
    busy,
    error,
    preview,
    notice,
    warnings,
    fieldErrors,
    hasMore,
    loadMore,
    submit,
    selectAssessment,
    clearMessages,
    refreshSelected,
  } = useAssessmentPolicies(initialAssessmentId);
  const publication = useAssessmentPublication(
    selected ?? null,
    itemsRevision + metadataRevision,
    refreshSelected,
  );
  if (!canRead)
    return <p role="alert">Bạn không có quyền xem cấu hình bài đánh giá trong không gian này.</p>;
  if (loading) return <p role="status">Đang tải bài đánh giá…</p>;

  const policy = selected?.policySnapshot.policy ?? typeDefaults[selectedType];
  const presetKey = selected ? "saved" : selectedType;
  const published = selected?.status === "PUBLISHED";
  const latestPublication =
    !publication.loading && publication.readiness?.assessmentId === selected?.id
      ? publication.readiness?.latestPublication
      : null;
  return (
    <section className="assessment-page grid min-w-0 gap-6">
      <h1 className="font-display text-2xl font-semibold">Cấu hình bài đánh giá</h1>
      <p className="text-muted">
        {canManage
          ? "Mỗi lần lưu tạo một phiên bản. Bài làm đã bắt đầu giữ nguyên cấu hình được gắn lúc bắt đầu."
          : "Bạn có quyền xem cấu hình và snapshot policy. Các trường bên dưới ở chế độ chỉ đọc."}
      </p>
      {error && (
        <p role="alert">
          {error}{" "}
          <button className={buttonClass} onClick={() => window.location.reload()}>
            Tải lại
          </button>
        </p>
      )}
      {notice && <p role="status">{notice}</p>}
      <WarningList warnings={warnings} />
      <label className="assessment-picker">
        Chọn đề
        <select
          className={inputClass}
          disabled={busy}
          value={selected?.id ?? ""}
          onChange={(e) => selectAssessment(e.target.value)}
        >
          <option value="">{canManage ? "Tạo đề mới" : "Chọn đề để xem cấu hình"}</option>
          {items.map((item) => (
            <option key={item.id} value={item.id}>
              {item.title} · phiên bản {item.policySnapshot.version}
            </option>
          ))}
        </select>
      </label>
      {hasMore && (
        <button className={buttonClass} disabled={busy} type="button" onClick={loadMore}>
          Tải thêm đề
        </button>
      )}
      {!items.length && (
        <p className="text-muted">
          {canManage
            ? "Chưa có đề. Nhập tên và cấu hình để tạo đề đầu tiên."
            : "Chưa có đề để xem."}
        </p>
      )}
      {selected && <p>Phiên bản cấu hình: {selected.policySnapshot.version}</p>}
      {selected && <AssessmentPublishBar key={selected.id} state={publication} />}
      {published && (
        <div
          role="status"
          className="border-brand/30 bg-brand-soft flex flex-col items-start gap-3 rounded-lg border p-4 sm:flex-row"
        >
          <span className="bg-paper text-brand shrink-0 rounded-md px-2 py-1 text-sm font-semibold">
            Đã phát hành
          </span>
          <div className="min-w-0">
            <p className="text-ink font-medium">
              Đề đã phát hành. Thay đổi được lưu vào bản nháp và chỉ áp dụng khi phát hành lại; bài
              làm đã gắn bản cũ không đổi.
            </p>
            {latestPublication &&
              selected.workspaceId === workspaceId &&
              canReadItemAnalysis(session, workspaceId) && (
                <Link
                  data-testid="assessment-item-analysis-link"
                  to={itemAnalysisPath(selected.id, latestPublication.id)}
                  className="text-brand hover:bg-paper active:bg-brand/15 focus-visible:outline-brand mt-2 inline-flex min-h-10 max-w-full cursor-pointer items-center gap-2 rounded-md px-2 font-semibold focus-visible:outline-2 focus-visible:outline-offset-2"
                >
                  <IconGrid /> Phân tích câu hỏi
                </Link>
              )}
          </div>
        </div>
      )}
      {(canManage || selected) && (
        <form
          key={`${selected?.id ?? "new"}-${selected?.policySnapshot.version ?? 0}`}
          onSubmit={submit}
          onChange={clearMessages}
          className="assessment-form"
        >
          <fieldset disabled={busy || !canManage} className="assessment-fields">
            <legend>Thông tin và giới hạn làm bài</legend>
            <div className="assessment-grid">
              <label className="sm:col-span-2">
                Tên đề
                <input
                  className={inputClass}
                  name="title"
                  required
                  maxLength={160}
                  defaultValue={selected?.title ?? ""}
                />
                {fieldErrors.title && <span role="alert">{fieldErrors.title}</span>}
              </label>
              <label>
                Loại đề
                <select
                  className={inputClass}
                  name="type"
                  value={selectedType}
                  onChange={(event) => changeType(event.target.value as AssessmentType)}
                >
                  {Object.entries(typeLabels).map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </select>
                {fieldErrors.type && <span role="alert">{fieldErrors.type}</span>}
              </label>
              <div
                key={`duration-${presetKey}`}
                role="group"
                aria-labelledby="assessment-duration-label"
                className="grid content-start gap-2"
              >
                <label id="assessment-duration-label" htmlFor="assessment-duration">
                  Thời gian làm bài (giây)
                </label>
                {unlimitedDuration && (
                  <p className="border-line bg-line/70 text-muted rounded-lg border border-dashed p-3">
                    Không giới hạn
                  </p>
                )}
                <input
                  id="assessment-duration"
                  className={inputClass}
                  type="number"
                  name="durationSeconds"
                  hidden={unlimitedDuration}
                  required={!unlimitedDuration}
                  disabled={unlimitedDuration}
                  min={1}
                  max={604800}
                  step={1}
                  defaultValue={policy.durationSeconds || ""}
                />
                <label className="text-muted flex items-start gap-2 text-sm">
                  <input
                    className="accent-brand mt-1 disabled:cursor-not-allowed"
                    type="checkbox"
                    name="unlimitedDuration"
                    checked={unlimitedDuration}
                    onChange={(event) => setUnlimitedDuration(event.target.checked)}
                  />
                  Không giới hạn thời lượng (vẫn theo giờ đóng đề)
                </label>
                {fieldErrors.durationSeconds && (
                  <span role="alert">{fieldErrors.durationSeconds}</span>
                )}
              </div>
              {(
                [
                  ["maxAttempts", "Số lần làm tối đa", policy.maxAttempts, 1, 100],
                  [
                    "reconnectGraceSeconds",
                    "Thời gian kết nối lại (giây; 0 = tắt)",
                    policy.reconnectGraceSeconds,
                    0,
                    604800,
                  ],
                ] as const
              ).map(([name, label, value, min, max]) => (
                <label key={`${name}-${presetKey}`}>
                  {label}
                  <input
                    className={inputClass}
                    type="number"
                    name={name}
                    required
                    min={min}
                    max={max}
                    step={1}
                    defaultValue={value}
                  />
                  {fieldErrors[name] && <span role="alert">{fieldErrors[name]}</span>}
                </label>
              ))}
            </div>
          </fieldset>
          <fieldset
            id="assessment-feedback"
            disabled={busy || !canManage}
            className="assessment-fields scroll-mt-6"
          >
            <legend>Phản hồi sau bài làm</legend>
            <div className="assessment-grid">
              <label key={`release-${presetKey}`}>
                Thời điểm công bố phản hồi
                <select
                  className={inputClass}
                  name="feedbackReleaseMode"
                  defaultValue={policy.feedbackReleaseMode}
                >
                  {Object.entries(releaseModeLabels).map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
              <label key={`detail-${presetKey}`}>
                Mức phản hồi
                <select
                  className={inputClass}
                  name="feedbackDetailLevel"
                  defaultValue={policy.feedbackDetailLevel}
                >
                  {Object.entries(detailLevelLabels).map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
            </div>
          </fieldset>
          <fieldset
            id="assessment-schedule"
            disabled={busy || !canManage}
            className="assessment-fields scroll-mt-6"
          >
            <legend>Lịch mở và đóng đề</legend>
            <p className="text-muted mb-4 text-sm">Theo giờ Việt Nam (UTC+7).</p>
            <div className="assessment-grid">
              {(
                [
                  ["opensAt", "Mở đề", policy?.opensAt],
                  ["closesAt", "Đóng đề", policy?.closesAt],
                ] as const
              ).map(([name, label, value]) => (
                <label key={name}>
                  {label}
                  <input
                    className={inputClass}
                    type="datetime-local"
                    name={name}
                    required
                    step={60}
                    defaultValue={value ? toVietnamTime(value) : ""}
                  />
                  {fieldErrors[name] && <span role="alert">{fieldErrors[name]}</span>}
                </label>
              ))}
            </div>
          </fieldset>
          <fieldset disabled={busy || !canManage} className="assessment-fields">
            <legend>Xáo trộn nội dung</legend>
            <div className="assessment-grid">
              <label key={`questions-${presetKey}`} className="assessment-check">
                <input
                  type="checkbox"
                  name="shuffleQuestions"
                  defaultChecked={policy.shuffleQuestions}
                />{" "}
                Xáo trộn câu hỏi
              </label>
              <label key={`answers-${presetKey}`} className="assessment-check">
                <input
                  type="checkbox"
                  name="shuffleAnswers"
                  defaultChecked={policy.shuffleAnswers}
                />{" "}
                Xáo trộn lựa chọn đáp án
              </label>
            </div>
          </fieldset>
          <RepetitionFields
            key={`${selected?.id ?? "new"}-${selected?.policySnapshot.version ?? 0}`}
            policy={selected?.policySnapshot.policy.repetition}
            disabled={busy || !canManage}
            fieldErrors={fieldErrors}
          />
          {canManage && (
            <div className="assessment-actions">
              <button className={buttonClass} disabled={busy} type="submit" value="preview">
                Xem trước
              </button>
              <button
                className={`${buttonClass} assessment-button-primary`}
                disabled={busy}
                type="submit"
                value="save"
              >
                {busy ? "Đang xử lý…" : "Lưu cấu hình"}
              </button>
            </div>
          )}
        </form>
      )}
      {selected ? (
        <>
          <AssessmentBlueprint
            key={selected.id}
            assessment={selected}
            itemsRevision={itemsRevision + metadataRevision}
            draftItemCount={draftItems?.id === selected.id ? draftItems.count : undefined}
            onApplied={() => setItemsRevision((value) => value + 1)}
          />
          <AssessmentComposer
            key={`${selected.id}:${itemsRevision}`}
            assessment={selected}
            canManage={canManage}
            onSaved={() => setMetadataRevision((value) => value + 1)}
            onDraftCountChange={(count) =>
              setDraftItems((previous) =>
                previous?.id === selected.id && previous.count === count
                  ? previous
                  : { id: selected.id, count },
              )
            }
          />
          <AssessmentPublishPanel assessment={selected} state={publication} />
          <AssessmentAssignPanel
            key={`assign-${selected.id}`}
            assessment={selected}
            publication={publication.readiness?.latestPublication ?? null}
            initialScopeAssignmentId={
              selected.id === initialAssessmentId
                ? (initialSelection.get("diagnosticScope") ?? undefined)
                : undefined
            }
            initialResultsAssignmentId={
              selected.id === initialAssessmentId
                ? (initialSelection.get("results") ?? undefined)
                : undefined
            }
          />
        </>
      ) : (
        canManage && <p>Lưu cấu hình đề trước khi chọn câu hỏi.</p>
      )}
      {preview && (
        <div role="status" className="border-line bg-paper rounded-xl border p-5">
          <h2 className="font-semibold">Xem trước theo giờ máy chủ</h2>
          <p>Giờ hiện tại: {displayTime(preview.serverTime)}</p>
          <p>{availabilityLabels[preview.availabilityStatus]}.</p>
          {preview.hypotheticalStartAt && preview.hypotheticalDeadlineAt && (
            <p>
              Giả định bắt đầu lúc {displayTime(preview.hypotheticalStartAt)}: hạn nộp{" "}
              {displayTime(preview.hypotheticalDeadlineAt)}. Hạn thật phụ thuộc thời điểm học sinh
              bắt đầu.
            </p>
          )}
          {preview.latestFullDurationStartAt && (
            <p>
              Bắt đầu muộn nhất {displayTime(preview.latestFullDurationStartAt)} để đủ thời gian làm
              bài.
            </p>
          )}
          <p>
            Tối đa {preview.policy.maxAttempts} lần ·{" "}
            {preview.policy.durationSeconds === 0
              ? "Không giới hạn thời lượng"
              : `${preview.policy.durationSeconds} giây/lần`}{" "}
            · Kết nối lại: {preview.policy.reconnectGraceSeconds} giây.
          </p>
          <p className="text-muted">Mất kết nối không dừng đồng hồ hoặc tự gia hạn hạn nộp bài.</p>
          <p>
            Phản hồi: {releaseModeLabels[preview.policy.feedbackReleaseMode]} ·{" "}
            {detailLevelLabels[preview.policy.feedbackDetailLevel]}.
          </p>
          <p>
            Xáo trộn câu: {preview.policy.shuffleQuestions ? "Có" : "Không"} · Xáo trộn đáp án:{" "}
            {preview.policy.shuffleAnswers ? "Có" : "Không"}.
          </p>
          <p>
            Lặp lại câu hỏi:{" "}
            {repetitionModeLabels[preview.policy.repetition?.mode ?? "ALLOW_REPEAT"]}
            {preview.policy.repetition?.mode === "MIXED" &&
              ` · ${preview.policy.repetition.unseenPercent}% câu chưa gặp`}
            {` · Khoảng cách: ${preview.policy.repetition?.minReuseIntervalDays ?? "Không giới hạn"}`}
            {preview.policy.repetition?.minReuseIntervalDays != null && " ngày"}
            {` · Giới hạn mỗi học sinh: ${preview.policy.repetition?.maxExposuresPerStudent ?? "Không giới hạn"}`}
          </p>
          <WarningList warnings={preview.warnings} />
          <p className="text-muted">Xem trước không tạo bài làm hoặc gia hạn thời gian.</p>
        </div>
      )}
    </section>
  );
}
function WarningList({ warnings }: { warnings: PolicyWarning[] }) {
  if (!warnings.length) return null;
  return (
    <ul role="alert" className="grid gap-1">
      {warnings.map((warning) => (
        <li key={warning}>⚠ {warningLabels[warning]}</li>
      ))}
    </ul>
  );
}

function displayTime(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "short",
    timeStyle: "medium",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}

function RepetitionFields({
  policy,
  disabled,
  fieldErrors,
}: {
  policy?: RepetitionPolicy;
  disabled: boolean;
  fieldErrors: Record<string, string>;
}) {
  const [mode, setMode] = useState<RepetitionMode>(policy?.mode ?? "ALLOW_REPEAT");
  return (
    <fieldset disabled={disabled} className="assessment-fields">
      <legend>Lặp lại câu hỏi</legend>
      <div className="assessment-grid">
        <label className="sm:col-span-2">
          Chế độ lặp câu hỏi
          <select
            name="repetitionMode"
            className={inputClass}
            value={mode}
            onChange={(event) => setMode(event.target.value as RepetitionMode)}
          >
            {Object.entries(repetitionModeLabels).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
          {(fieldErrors.mode || fieldErrors.repetition) && (
            <span role="alert">{fieldErrors.mode || fieldErrors.repetition}</span>
          )}
        </label>
        {(
          [
            [
              "unseenPercent",
              "Tỷ lệ câu chưa gặp (%)",
              policy?.unseenPercent,
              1,
              99,
              mode !== "MIXED",
            ],
            [
              "minReuseIntervalDays",
              "Khoảng cách tối thiểu (ngày)",
              policy?.minReuseIntervalDays,
              0,
              365,
              mode === "UNSEEN_ONLY",
            ],
            [
              "maxExposuresPerStudent",
              "Giới hạn hiển thị mỗi học sinh",
              policy?.maxExposuresPerStudent,
              1,
              100,
              mode === "UNSEEN_ONLY",
            ],
          ] as const
        ).map(([name, label, value, min, max, inputDisabled]) => (
          <label key={name}>
            {label}
            <input
              className={inputClass}
              name={name}
              type="number"
              min={min}
              max={max}
              step={1}
              disabled={inputDisabled}
              required={name === "unseenPercent" && mode === "MIXED"}
              defaultValue={value ?? ""}
              aria-describedby="repetition-help"
            />
            {fieldErrors[name] && <span role="alert">{fieldErrors[name]}</span>}
          </label>
        ))}
        <p id="repetition-help" className="text-muted sm:col-span-2">
          Khoảng cách và giới hạn để trống là không giới hạn; 0 ngày cho phép dùng lại ngay nếu đủ
          điều kiện. Lịch sử tính khi nộp bài, theo từng học sinh trong không gian này, qua các lớp
          và bài đánh giá. Chế độ kết hợp dùng câu chưa gặp và câu có kết quả chấm gần nhất là sai;
          bù giữa hai nhóm phải báo đổi tỷ lệ.
        </p>
      </div>
    </fieldset>
  );
}
