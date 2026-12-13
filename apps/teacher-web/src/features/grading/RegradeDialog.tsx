import { Button, CountedTextarea, Dialog } from "@teachmate/ui";
import { useId, useState, type RefObject } from "react";
import { IconAlert } from "../assessments/ui/icons";
import { studentName } from "../assignments/assignmentLabels";
import { answerLabel, badgeClass, points, resultAction } from "./resultLabels";
import type { PreviewState, RegradeActionState } from "./useRegrade";

export function RegradeDialog({
  questionId,
  position,
  previewState,
  regradeState,
  onPreview,
  onConfirm,
  onClose,
  fallbackFocusRef,
}: {
  questionId: string;
  position: number;
  previewState: PreviewState;
  regradeState: RegradeActionState;
  onPreview: (questionId: string, correctedVersion: number) => void;
  onConfirm: (questionId: string, correctedVersion: number, reason: string) => void;
  onClose: () => void;
  fallbackFocusRef: RefObject<HTMLButtonElement | null>;
}) {
  const versionInputId = useId();
  const [versionText, setVersionText] = useState("");
  const [reason, setReason] = useState("");

  const parsedVersion = Number(versionText.trim());
  const previewBusy = previewState.kind === "pending";
  const submitBusy = regradeState.kind === "pending";
  const busy = previewBusy || submitBusy;

  const previewData = previewState.kind === "ready" ? previewState.data : null;
  const trimmedReason = reason.trim();
  const canConfirm =
    previewData !== null &&
    trimmedReason.length > 0 &&
    trimmedReason.length <= 500 &&
    !busy &&
    regradeState.kind !== "success";

  const versionFieldError =
    previewState.kind === "invalid"
      ? previewState.fieldErrors?.correctedVersion
      : regradeState.kind === "invalid"
        ? regradeState.fieldErrors?.correctedVersion
        : undefined;

  const reasonFieldError =
    regradeState.kind === "invalid" ? regradeState.fieldErrors?.reason : undefined;

  return (
    <Dialog
      title={`Chấm lại Câu ${position}`}
      description="Kiểm tra đáp án mới và điểm dự kiến trước khi xác nhận chấm lại."
      busy={busy}
      onClose={onClose}
      fallbackFocusRef={fallbackFocusRef}
    >
      <div className="mt-4 min-w-0 space-y-4">
        <div className="min-w-0 space-y-2">
          <label htmlFor={versionInputId} className="text-ink block text-sm font-semibold">
            Phiên bản đáp án mới
          </label>
          <div className="grid min-w-0 gap-2 sm:grid-cols-[minmax(0,1fr)_auto]">
            <input
              id={versionInputId}
              type="number"
              min={2}
              step={1}
              inputMode="numeric"
              placeholder="Ví dụ: 3"
              value={versionText}
              disabled={busy}
              aria-invalid={versionFieldError ? true : undefined}
              onChange={(event) => setVersionText(event.target.value)}
              className="border-line bg-paper focus-visible:ring-brand/30 min-h-11 w-full min-w-0 rounded-xl border px-3 py-2 text-sm focus-visible:ring-4 disabled:opacity-60"
            />
            <Button
              type="button"
              className={`${resultAction} sm:w-auto`}
              disabled={busy}
              onClick={() => onPreview(questionId, parsedVersion)}
            >
              {previewBusy ? "Đang xem trước…" : "Xem trước"}
            </Button>
          </div>
          {versionFieldError && (
            <p role="alert" className="text-danger text-sm">
              {versionFieldError}
            </p>
          )}
          <p className="text-muted text-xs">
            <a href="/questions" className="action-link text-brand">
              Sửa đáp án trong Ngân hàng câu hỏi để tạo phiên bản mới
            </a>
          </p>
        </div>

        {(previewState.kind === "forbidden" ||
          previewState.kind === "notFound" ||
          previewState.kind === "invalid" ||
          previewState.kind === "error") && (
          <div role="alert" className="blueprint-callout blueprint-callout-danger">
            <IconAlert className="size-4 shrink-0" />
            <span className="wrap-anywhere min-w-0 flex-1">{previewState.message}</span>
          </div>
        )}

        {previewData && (
          <div className="border-line bg-app min-w-0 space-y-3 rounded-xl border p-3">
            <dl className="grid min-w-0 gap-2 text-sm sm:grid-cols-2">
              <div className="border-line bg-paper min-w-0 rounded-lg border p-2.5">
                <dt className="text-muted text-xs font-semibold">
                  Đáp án cũ (v{previewData.fromVersion})
                </dt>
                <dd className="text-ink wrap-anywhere mt-1 font-semibold">
                  {answerLabel(previewData.oldKey)}
                </dd>
              </div>
              <div className="border-line bg-paper min-w-0 rounded-lg border p-2.5">
                <dt className="text-muted text-xs font-semibold">
                  Đáp án mới (v{previewData.toVersion})
                </dt>
                <dd className="text-brand wrap-anywhere mt-1 font-semibold">
                  {answerLabel(previewData.newKey)}
                </dd>
              </div>
            </dl>

            <p className="text-ink text-sm font-semibold">
              {previewData.changedCount} bài sẽ được chấm lại
              {previewData.unchangedCount > 0
                ? ` (${previewData.unchangedCount} bài không đổi)`
                : ""}
            </p>

            {previewData.attempts.length === 0 ? (
              <p className="text-muted text-sm">Chưa có bài nộp nào chịu ảnh hưởng.</p>
            ) : (
              <ul
                aria-label="Danh sách bài dự kiến chấm lại"
                className="grid max-h-60 min-w-0 gap-1.5 overflow-y-auto pr-0.5"
              >
                {previewData.attempts.map((row) => (
                  <li
                    key={row.attemptId}
                    className="border-line bg-paper grid min-w-0 grid-cols-1 items-center gap-2 rounded-lg border px-3 py-2 text-sm xl:grid-cols-[minmax(0,1.5fr)_minmax(0,1fr)_auto]"
                  >
                    <span className="text-ink wrap-anywhere min-w-0 font-semibold">
                      {studentName(row.student.displayName)}
                    </span>
                    <span className="text-ink min-w-0 tabular-nums">
                      {points(row.oldScore)} → {points(row.newScore)}
                    </span>
                    <span
                      className={`${badgeClass} justify-self-start xl:justify-self-end ${
                        row.changed
                          ? "border-attention/45 bg-attention/20 text-ink"
                          : "border-line bg-app text-muted"
                      }`}
                    >
                      {row.changed ? "Thay đổi" : "Không đổi"}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        <div className="min-w-0 space-y-1">
          <CountedTextarea
            label="Lý do chấm lại"
            value={reason}
            limit={500}
            required
            disabled={busy || regradeState.kind === "success"}
            error={reasonFieldError}
            onChange={setReason}
          />
          <p className="text-muted text-xs">
            Không ghi thông tin cá nhân của học sinh vào lý do (lý do được lưu vào nhật ký kiểm
            toán).
          </p>
        </div>

        <p className="blueprint-callout blueprint-callout-warning text-xs">
          Đáp án đã sửa sẽ dùng để chấm các bài nộp mới ở mọi lớp được giao đề này. Các bài đã nộp ở
          lớp khác cần giáo viên phụ trách lớp đó chấm lại.
        </p>

        {regradeState.kind === "success" && (
          <p role="status" className="blueprint-callout blueprint-callout-success">
            Đã chấm lại {regradeState.receipt.changedCount} bài;{" "}
            {regradeState.receipt.unchangedCount} bài không đổi.
          </p>
        )}

        {(regradeState.kind === "forbidden" ||
          regradeState.kind === "notFound" ||
          regradeState.kind === "conflict" ||
          regradeState.kind === "invalid" ||
          regradeState.kind === "error") && (
          <div role="alert" className="blueprint-callout blueprint-callout-danger">
            <IconAlert className="size-4 shrink-0" />
            <span className="wrap-anywhere min-w-0 flex-1">{regradeState.message}</span>
          </div>
        )}

        <div className="flex flex-wrap justify-end gap-2 pt-2">
          <Button
            type="button"
            className={`${resultAction} sm:w-auto`}
            disabled={busy}
            onClick={onClose}
          >
            {regradeState.kind === "success" ? "Đóng" : "Hủy"}
          </Button>
          <Button
            type="button"
            className={`${resultAction} assessment-button-primary sm:w-auto`}
            disabled={!canConfirm}
            onClick={() => {
              if (previewData) onConfirm(questionId, previewData.toVersion, reason);
            }}
          >
            {submitBusy
              ? "Đang chấm lại…"
              : `Chấm lại ${previewData ? previewData.changedCount : 0} bài`}
          </Button>
        </div>
      </div>
    </Dialog>
  );
}
