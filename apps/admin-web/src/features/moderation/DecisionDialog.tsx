import { ConfirmDialog } from "@teachmate/ui";
import { useId, useRef, useState } from "react";
import { failure } from "./presentation";
import { IconAlert, IconSpinner } from "./icons";

export function DecisionDialog({
  label,
  target,
  consequences,
  warning,
  submit,
  onDone,
  onConflict,
  onClose,
}: {
  label: string;
  target: string;
  consequences: string[];
  warning?: boolean;
  submit: (reason: string) => Promise<unknown>;
  onDone: () => void;
  onConflict: () => void;
  onClose: () => void;
}) {
  const id = useId();
  const input = useRef<HTMLTextAreaElement>(null);
  const pending = useRef(false);
  const [busy, setBusy] = useState(false);
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const [fieldError, setFieldError] = useState("");

  async function confirm() {
    if (pending.current) return;
    const text = reason.trim();
    if (!text || text.length > 500) {
      setFieldError("Nhập lý do từ 1 đến 500 ký tự.");
      input.current?.focus();
      return;
    }
    pending.current = true;
    setBusy(true);
    setError("");
    setFieldError("");
    try {
      await submit(text);
      onDone();
    } catch (cause) {
      const problem = failure(cause);
      if (problem.status === 409) {
        onConflict();
        return;
      }
      const issue = problem.fields?.find((field) => field.field === "/reason");
      if (issue) setFieldError(issue.message);
      else setError(problem.message);
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  return (
    <ConfirmDialog
      title={label}
      description={target}
      confirmLabel={label}
      warning={warning}
      busy={busy}
      onConfirm={() => void confirm()}
      onCancel={onClose}
    >
      <ul
        className={`mt-4 grid gap-2 rounded-xl p-3 text-sm ${warning ? "bg-danger-soft text-danger" : "bg-app text-ink"}`}
      >
        {consequences.map((line) => (
          <li key={line} className="flex items-start gap-2">
            <IconAlert className="mt-0.5 size-4" />
            <span>{line}</span>
          </li>
        ))}
      </ul>
      <label htmlFor={id} className="mt-4 block text-sm font-semibold">
        Lý do <span className="text-danger">*</span>
      </label>
      <textarea
        ref={input}
        id={id}
        rows={4}
        value={reason}
        maxLength={500}
        required
        disabled={busy}
        onChange={(event) => {
          setReason(event.target.value);
          setFieldError("");
        }}
        aria-invalid={!!fieldError}
        aria-describedby={`${id}-count${fieldError ? ` ${id}-error` : ""}`}
        className="border-line bg-paper focus-visible:ring-brand/30 mt-2 block w-full min-w-0 resize-y rounded-xl border p-3 text-sm focus-visible:ring-4 disabled:opacity-60"
      />
      <p id={`${id}-count`} className="text-muted mt-1 text-right text-xs">
        {reason.length}/500 ký tự
      </p>
      {fieldError && (
        <p id={`${id}-error`} role="alert" className="text-danger text-sm">
          {fieldError}
        </p>
      )}
      {error && (
        <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-xl p-3 text-sm">
          {error}
        </p>
      )}
      {busy && (
        <p role="status" className="text-muted mt-3 flex items-center gap-2 text-sm">
          <IconSpinner /> Đang ghi quyết định…
        </p>
      )}
    </ConfirmDialog>
  );
}
