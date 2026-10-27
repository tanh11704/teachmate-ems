import { toVietnamTime, type PolicyWarning } from "./api";
import {
  availabilityLabels,
  detailLevelLabels,
  releaseModeLabels,
  warningLabels,
} from "./policyLabels";
import { useAssessmentPolicies } from "./useAssessmentPolicies";

const inputClass = "assessment-input";
const buttonClass = "assessment-button";

export function AssessmentPolicies() {
  const {
    canRead,
    canManage,
    items,
    selected,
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
  } = useAssessmentPolicies();
  if (!canRead)
    return <p role="alert">Bạn không có quyền xem cấu hình bài đánh giá trong không gian này.</p>;
  if (loading) return <p role="status">Đang tải bài đánh giá…</p>;

  const policy = selected?.policySnapshot.policy;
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
              {(
                [
                  [
                    "durationSeconds",
                    "Thời gian làm bài (giây)",
                    policy?.durationSeconds ?? 3600,
                    1,
                    604800,
                  ],
                  ["maxAttempts", "Số lần làm tối đa", policy?.maxAttempts ?? 1, 1, 100],
                  [
                    "reconnectGraceSeconds",
                    "Thời gian kết nối lại (giây; 0 = tắt)",
                    policy?.reconnectGraceSeconds ?? 0,
                    0,
                    604800,
                  ],
                ] as const
              ).map(([name, label, value, min, max]) => (
                <label key={name}>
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
          <fieldset disabled={busy || !canManage} className="assessment-fields">
            <legend>Phản hồi sau bài làm</legend>
            <div className="assessment-grid">
              <label>
                Thời điểm công bố phản hồi
                <select
                  className={inputClass}
                  name="feedbackReleaseMode"
                  defaultValue={policy?.feedbackReleaseMode ?? "AFTER_WINDOW_CLOSE"}
                >
                  {Object.entries(releaseModeLabels).map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Mức phản hồi
                <select
                  className={inputClass}
                  name="feedbackDetailLevel"
                  defaultValue={policy?.feedbackDetailLevel ?? "SCORE_AND_CORRECTNESS"}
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
          <fieldset disabled={busy || !canManage} className="assessment-fields">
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
                    step={1}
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
              <label className="assessment-check">
                <input
                  type="checkbox"
                  name="shuffleQuestions"
                  defaultChecked={policy?.shuffleQuestions ?? false}
                />{" "}
                Xáo trộn câu hỏi
              </label>
              <label className="assessment-check">
                <input
                  type="checkbox"
                  name="shuffleAnswers"
                  defaultChecked={policy?.shuffleAnswers ?? false}
                />{" "}
                Xáo trộn lựa chọn đáp án
              </label>
            </div>
          </fieldset>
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
            Tối đa {preview.policy.maxAttempts} lần · {preview.policy.durationSeconds} giây/lần ·
            Kết nối lại: {preview.policy.reconnectGraceSeconds} giây.
          </p>
          <p>
            Phản hồi: {releaseModeLabels[preview.policy.feedbackReleaseMode]} ·{" "}
            {detailLevelLabels[preview.policy.feedbackDetailLevel]}.
          </p>
          <p>
            Xáo trộn câu: {preview.policy.shuffleQuestions ? "Có" : "Không"} · Xáo trộn đáp án:{" "}
            {preview.policy.shuffleAnswers ? "Có" : "Không"}.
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
