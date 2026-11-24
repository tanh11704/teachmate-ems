import type { ApiFieldError } from "@teachmate/api-client";
import { ConfirmDialog } from "@teachmate/ui";
import { useId, useState, type RefObject } from "react";
import type { DirectoryKind } from "./api";
import { IconAlert } from "./icons";

export const reasonMaxLength = 500;

const consequences: Record<DirectoryKind, Record<"lock" | "unlock", string[]>> = {
  accounts: {
    lock: [
      "Tài khoản chuyển sang trạng thái Đã khóa và không thể đăng nhập.",
      "Tất cả phiên đăng nhập sẽ bị thu hồi.",
    ],
    unlock: ["Tài khoản có thể đăng nhập lại; các phiên cũ không được khôi phục."],
  },
  tenants: {
    lock: [
      "Thành viên mất quyền truy cập ở yêu cầu kế tiếp.",
      "Dữ liệu của tenant được giữ nguyên.",
    ],
    unlock: ["Thành viên đang hoạt động lấy lại quyền truy cập ở yêu cầu kế tiếp."],
  },
};

export function LockDialog({
  kind,
  lock,
  targetLabel,
  pending,
  error,
  fieldErrors,
  onConfirm,
  onCancel,
  fallbackFocusRef,
}: {
  kind: DirectoryKind;
  lock: boolean;
  targetLabel: string;
  pending: boolean;
  error: string;
  fieldErrors: ApiFieldError[];
  onConfirm: (reason: string) => void;
  onCancel: () => void;
  fallbackFocusRef?: RefObject<HTMLElement | null>;
}) {
  const [reason, setReason] = useState("");
  const [localError, setLocalError] = useState("");
  const reasonId = useId();
  const counterId = useId();
  const errorId = useId();
  const serverReasonError = fieldErrors.find((item) => item.field === "/reason")?.message;
  const reasonError = localError || serverReasonError;
  const noun = kind === "accounts" ? "tài khoản" : "tenant";
  const trimmed = reason.trim();

  function confirm() {
    if (!trimmed) {
      setLocalError("Vui lòng nhập lý do.");
      document.getElementById(reasonId)?.focus();
      return;
    }
    if (trimmed.length > reasonMaxLength) {
      setLocalError(`Lý do tối đa ${reasonMaxLength} ký tự.`);
      return;
    }
    setLocalError("");
    onConfirm(trimmed);
  }

  return (
    <ConfirmDialog
      title={lock ? `Khóa ${noun}` : `Mở khóa ${noun}`}
      description="Thao tác có hiệu lực ngay và được ghi vào nhật ký quản trị."
      confirmLabel={lock ? `Khóa ${noun}` : `Mở khóa ${noun}`}
      warning={lock}
      busy={pending}
      onConfirm={confirm}
      onCancel={onCancel}
      fallbackFocusRef={fallbackFocusRef}
    >
      <p className="border-line bg-app/60 mt-4 rounded-xl border p-3 text-sm">
        <span className="text-muted block text-xs">Đối tượng</span>
        <span className="block break-all font-semibold">{targetLabel}</span>
      </p>
      <ul
        className={`mt-3 grid gap-1.5 rounded-xl p-4 text-sm ${lock ? "bg-danger-soft text-danger" : "bg-brand-soft text-ink"}`}
      >
        {consequences[kind][lock ? "lock" : "unlock"].map((line) => (
          <li key={line} className="flex min-w-0 items-start gap-2 break-words">
            <IconAlert className="mt-0.5 size-4" />
            <span className="min-w-0">{line}</span>
          </li>
        ))}
      </ul>
      <div className="mt-5 grid gap-1.5">
        <label htmlFor={reasonId} className="text-sm font-semibold">
          Lý do <span className="text-danger">*</span>
        </label>
        <textarea
          id={reasonId}
          value={reason}
          maxLength={reasonMaxLength}
          rows={4}
          required
          disabled={pending}
          aria-invalid={reasonError ? true : undefined}
          aria-describedby={`${counterId}${reasonError ? ` ${errorId}` : ""}`}
          onChange={(event) => {
            setReason(event.target.value);
            if (localError) setLocalError("");
          }}
          placeholder="Ví dụ: Phát hiện đăng nhập bất thường theo yêu cầu hỗ trợ #123"
          className={`bg-paper focus-visible:ring-brand/30 w-full min-w-0 resize-y rounded-xl border px-3 py-2.5 outline-none focus-visible:ring-4 disabled:opacity-60 ${reasonError ? "border-danger" : "border-line focus-visible:border-brand"}`}
        />
        <div className="flex flex-wrap items-start justify-between gap-2 text-xs">
          <span id={errorId} className="text-danger min-w-0 font-semibold">
            {reasonError}
          </span>
          <span id={counterId} className="text-muted ml-auto tabular-nums">
            {reason.length}/{reasonMaxLength} ký tự
          </span>
        </div>
      </div>
      {error && !serverReasonError && (
        <p
          role="alert"
          className="bg-danger-soft text-danger mt-4 flex items-start gap-2 rounded-xl p-3 text-sm font-semibold"
        >
          <IconAlert className="mt-0.5 size-4" />
          <span className="min-w-0 break-words">{error}</span>
        </p>
      )}
    </ConfirmDialog>
  );
}
