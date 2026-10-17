import { toVietnamTime } from "./api";
import { useAssessmentPolicies } from "./useAssessmentPolicies";

const inputClass = "border-line bg-paper text-ink w-full rounded-lg border p-3 focus:outline-brand";
const buttonClass = "border-line bg-paper text-ink rounded-lg border px-4 py-3 disabled:opacity-50";

export function AssessmentPolicies() {
  const {
    allowed,
    items,
    selected,
    loading,
    busy,
    error,
    preview,
    notice,
    fieldErrors,
    submit,
    selectAssessment,
    clearMessages,
  } = useAssessmentPolicies();
  if (!allowed)
    return <p role="alert">Bạn không có quyền cấu hình bài đánh giá trong không gian này.</p>;
  if (loading) return <p role="status">Đang tải bài đánh giá…</p>;

  const policy = selected?.policySnapshot.policy;
  return (
    <section className="grid gap-6">
      <h1 className="font-display text-2xl font-semibold">Cấu hình bài đánh giá</h1>
      <p className="text-muted">
        Mỗi lần lưu tạo một phiên bản. Bài làm đã bắt đầu giữ nguyên cấu hình được gắn lúc bắt đầu.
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
      <label>
        Chọn đề
        <select
          className={inputClass}
          disabled={busy}
          value={selected?.id ?? ""}
          onChange={(e) => selectAssessment(e.target.value)}
        >
          <option value="">Tạo đề mới</option>
          {items.map((item) => (
            <option key={item.id} value={item.id}>
              {item.title} · phiên bản {item.policySnapshot.version}
            </option>
          ))}
        </select>
      </label>
      {!items.length && (
        <p className="text-muted">Chưa có đề. Nhập tên và cấu hình để tạo đề đầu tiên.</p>
      )}
      <form
        key={`${selected?.id ?? "new"}-${selected?.policySnapshot.version ?? 0}`}
        onSubmit={submit}
        onChange={clearMessages}
        className="grid gap-4"
      >
        <fieldset disabled={busy} className="grid gap-4 sm:grid-cols-2">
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
          <label>
            Đáp án và phản hồi
            <select
              className={inputClass}
              name="feedbackMode"
              defaultValue={policy?.feedbackMode ?? "HIDDEN"}
            >
              <option value="HIDDEN">Ẩn</option>
              <option value="AFTER_SUBMIT">Sau khi nộp</option>
              <option value="AFTER_WINDOW">Sau khi đóng đề</option>
            </select>
          </label>
          {(
            [
              ["opensAt", "Mở đề", policy?.opensAt],
              ["closesAt", "Đóng đề", policy?.closesAt],
            ] as const
          ).map(([name, label, value]) => (
            <label key={name}>
              {label} (Asia/Ho_Chi_Minh)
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
          <label>
            <input
              type="checkbox"
              name="shuffleQuestions"
              defaultChecked={policy?.shuffleQuestions ?? false}
            />{" "}
            Xáo trộn câu hỏi
          </label>
          <label>
            <input
              type="checkbox"
              name="shuffleAnswers"
              defaultChecked={policy?.shuffleAnswers ?? false}
            />{" "}
            Xáo trộn lựa chọn đáp án
          </label>
        </fieldset>
        <div className="flex flex-wrap gap-3">
          <button className={buttonClass} disabled={busy} type="submit" value="preview">
            Xem trước
          </button>
          <button className={buttonClass} disabled={busy} type="submit" value="save">
            {busy ? "Đang xử lý…" : "Lưu cấu hình"}
          </button>
        </div>
      </form>
      {preview && (
        <div role="status" className="border-line bg-paper rounded-xl border p-5">
          <h2 className="font-semibold">Xem trước theo giờ máy chủ</h2>
          <p>Giờ hiện tại: {displayTime(preview.serverTime)}</p>
          <p>
            {preview.canStart
              ? `Nếu bắt đầu ngay, hạn nộp: ${displayTime(preview.latestDeadline!)}`
              : "Hiện tại đề chưa mở hoặc đã đóng."}
          </p>
          <p>
            Tối đa {preview.policy.maxAttempts} lần · {preview.policy.durationSeconds} giây/lần ·
            Kết nối lại: {preview.policy.reconnectGraceSeconds} giây.
          </p>
          <p>
            Đáp án và phản hồi:{" "}
            {
              { HIDDEN: "Ẩn", AFTER_SUBMIT: "Sau khi nộp", AFTER_WINDOW: "Sau khi đóng đề" }[
                preview.policy.feedbackMode
              ]
            }
            .
          </p>
          <p>
            Xáo trộn câu: {preview.policy.shuffleQuestions ? "Có" : "Không"} · Xáo trộn đáp án:{" "}
            {preview.policy.shuffleAnswers ? "Có" : "Không"}.
          </p>
          <p className="text-muted">Xem trước không tạo bài làm hoặc gia hạn thời gian.</p>
        </div>
      )}
    </section>
  );
}
function displayTime(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "short",
    timeStyle: "medium",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}
