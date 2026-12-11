import { ApiError } from "@teachmate/api-client";
import { Dialog } from "@teachmate/ui";
import { useEffect, useRef, useState } from "react";
import type { ActiveStudentItem, ActiveStudentReconciliation, subscriptionsApi } from "./api";

type Props = {
  api: ReturnType<typeof subscriptionsApi>;
  workspaceId: string;
  month: string;
  onClose: () => void;
  onSaved: () => void;
};

export function ActiveStudentDisplayName({ displayName, studentId }: ActiveStudentItem) {
  return displayName ?? `Tài khoản không hoạt động (${studentId.slice(0, 8)}…)`;
}

export function ActiveStudentReconcileDialog({ api, workspaceId, month, onClose, onSaved }: Props) {
  const [preview, setPreview] = useState<ActiveStudentReconciliation>();
  const [reason, setReason] = useState("");
  const [feedback, setFeedback] = useState<{ text: string; error: boolean }>();
  const [attempt, setAttempt] = useState(0);
  const [loading, setLoading] = useState(true);
  const [sending, setSending] = useState(false);
  const locked = useRef(false);
  const alive = useRef(true);
  useEffect(() => {
    alive.current = true;
    let active = true;
    api.reconcileActiveStudents(workspaceId, month).then(
      (value) => {
        if (!active) return;
        setPreview(value);
        setLoading(false);
      },
      (cause: unknown) => {
        if (!active) return;
        setFeedback({
          text: cause instanceof ApiError ? cause.message : "Không thể tải bản xem trước.",
          error: true,
        });
        setLoading(false);
      },
    );
    return () => {
      active = false;
      alive.current = false;
    };
  }, [api, workspaceId, month, attempt]);

  function reload() {
    setPreview(undefined);
    setLoading(true);
    setAttempt((value) => value + 1);
  }

  const trimmed = reason.trim();
  const canSubmit = preview && !loading && trimmed.length > 0 && trimmed.length <= 500;
  async function submit() {
    if (!canSubmit || locked.current) return;
    locked.current = true;
    setSending(true);
    setFeedback(undefined);
    try {
      await api.reviseActiveStudents(workspaceId, month, {
        expectedRevision: preview.latestRevision,
        reason: trimmed,
      });
      if (alive.current) onSaved();
    } catch (cause: unknown) {
      if (!alive.current) return;
      if (cause instanceof ApiError && cause.status === 409) {
        setFeedback({
          text: "Bản chốt vừa thay đổi. Vui lòng xem lại trước khi xác nhận.",
          error: false,
        });
        reload();
      } else {
        setFeedback({
          text: cause instanceof ApiError ? cause.message : "Không thể lưu bản đối soát.",
          error: !(cause instanceof ApiError && cause.status === 422),
        });
      }
    } finally {
      locked.current = false;
      if (alive.current) setSending(false);
    }
  }

  return (
    <Dialog title={`Đối soát tháng ${month}`} onClose={onClose} busy={sending}>
      <form
        className="grid gap-3"
        onSubmit={(event) => {
          event.preventDefault();
          void submit();
        }}
      >
        {loading && <p role="status">Đang tải bản xem trước…</p>}
        {preview && (
          <>
            <p>Số đã chốt: {preview.recordedCount ?? "—"}</p>
            <p>Số tính lại: {preview.recomputedCount}</p>
            {(
              [
                ["Thêm", preview.added],
                ["Bớt", preview.removed],
              ] as const
            ).map(([label, items]) => (
              <section key={label} aria-label={label}>
                <h3 className="font-semibold">
                  {label} ({items.length})
                </h3>
                {items.length ? (
                  <ul className="list-inside list-disc">
                    {items.map((item) => (
                      <li key={item.studentId}>
                        <ActiveStudentDisplayName {...item} />
                      </li>
                    ))}
                  </ul>
                ) : (
                  <p className="text-muted">Không có học sinh.</p>
                )}
              </section>
            ))}
          </>
        )}
        {feedback && (
          <p
            role={feedback.error ? "alert" : "status"}
            className={feedback.error ? "text-danger" : "text-muted"}
          >
            {feedback.text}
          </p>
        )}
        <label className="grid gap-1">
          Lý do
          <textarea
            required
            maxLength={500}
            disabled={sending}
            value={reason}
            onChange={(event) => setReason(event.target.value)}
            className="border-line bg-paper rounded-lg border p-2"
          />
          <span className="text-muted text-sm">{reason.length}/500 ký tự</span>
        </label>
        <button
          type="submit"
          disabled={!canSubmit || sending}
          className="bg-brand text-paper justify-self-end rounded-lg px-4 py-2 disabled:opacity-50"
        >
          {sending ? "Đang gửi…" : "Xác nhận đối soát"}
        </button>
      </form>
    </Dialog>
  );
}
