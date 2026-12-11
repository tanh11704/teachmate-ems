import { useEffect, useId, useRef, useState, type ReactNode, type RefObject } from "react";
import { motion, useIsPresent } from "framer-motion";
import { panelTransition } from "./motion";

/**
 * Native modal dialog. Render it inside `<AnimatePresence>` at the call site so closing plays the
 * exit animation before the element (and its modal state) is removed.
 */
export function Dialog({
  title,
  children,
  onClose,
  busy = false,
  panel = false,
  description,
  fallbackFocusRef,
}: {
  title: string;
  children: ReactNode;
  onClose: () => void;
  busy?: boolean;
  panel?: boolean;
  description?: string;
  fallbackFocusRef?: RefObject<HTMLElement | null>;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const descriptionId = useId();
  const isPresent = useIsPresent();
  const [previous] = useState(() =>
    typeof document === "undefined" ? null : document.activeElement,
  );
  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => {
      dialog?.close();
      if (previous instanceof HTMLElement && previous.isConnected) previous.focus();
      else if (fallbackFocusRef?.current?.isConnected) fallbackFocusRef.current.focus();
    };
  }, [previous, fallbackFocusRef]);
  return (
    <motion.dialog
      ref={ref}
      data-state={isPresent ? "open" : "closed"}
      initial={panel ? { x: "100%" } : { opacity: 0, scale: 0.96, y: 8 }}
      animate={panel ? { x: 0 } : { opacity: 1, scale: 1, y: 0 }}
      exit={panel ? { x: "100%" } : { opacity: 0, scale: 0.96, y: 8 }}
      transition={panelTransition}
      aria-labelledby={titleId}
      aria-describedby={description ? descriptionId : undefined}
      aria-modal="true"
      className={`tm-dialog border-line bg-paper text-ink backdrop:bg-ink/40 fixed rounded-xl border p-5 shadow-2xl sm:p-7 ${panel ? "inset-y-0 left-auto right-0 m-0 h-dvh max-h-dvh w-full max-w-4xl overflow-y-auto rounded-none" : "m-auto max-h-[90dvh] w-[calc(100%-2rem)] max-w-lg overflow-y-auto"}`}
      onCancel={(event) => {
        event.preventDefault();
        event.stopPropagation();
        if (!busy && isPresent) onClose();
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget && !busy && isPresent) {
          const box = event.currentTarget.getBoundingClientRect();
          if (
            event.clientX < box.left ||
            event.clientX > box.right ||
            event.clientY < box.top ||
            event.clientY > box.bottom
          )
            onClose();
        }
      }}
    >
      <div className="mb-5 flex items-start justify-between gap-4">
        <h2 id={titleId} className="text-xl font-bold">
          {title}
        </h2>
        <button
          type="button"
          className="text-muted enabled:hover:bg-app enabled:hover:text-ink grid size-9 shrink-0 place-items-center rounded-md disabled:opacity-50"
          aria-label="Đóng hộp thoại"
          disabled={busy || !isPresent}
          onClick={onClose}
        >
          ✕
        </button>
      </div>
      {description && (
        <p id={descriptionId} className="text-muted">
          {description}
        </p>
      )}
      {children}
    </motion.dialog>
  );
}
export function ConfirmDialog({
  children,
  title,
  description,
  confirmLabel = "Xác nhận",
  pendingLabel = "Đang xử lý…",
  onConfirm,
  onCancel,
  busy = false,
  warning = false,
  fallbackFocusRef,
  confirmButtonRef,
  confirmDisabled = false,
  buttonClassName = "",
}: {
  title: string;
  description: string;
  children?: ReactNode;
  confirmLabel?: string;
  pendingLabel?: string;
  onConfirm: () => void;
  onCancel: () => void;
  busy?: boolean;
  warning?: boolean;
  fallbackFocusRef?: RefObject<HTMLElement | null>;
  confirmButtonRef?: RefObject<HTMLButtonElement | null>;
  confirmDisabled?: boolean;
  buttonClassName?: string;
}) {
  return (
    <Dialog
      title={title}
      description={description}
      onClose={onCancel}
      busy={busy}
      fallbackFocusRef={fallbackFocusRef}
    >
      {children}
      <div className="mt-6 flex flex-wrap justify-end gap-3">
        <button
          type="button"
          autoFocus
          disabled={busy}
          onClick={onCancel}
          className={`border-line enabled:hover:bg-app rounded-md border px-4 py-2 font-semibold disabled:opacity-50 ${buttonClassName}`}
        >
          Hủy
        </button>
        <button
          type="button"
          disabled={busy || confirmDisabled}
          ref={confirmButtonRef}
          onClick={onConfirm}
          className={`rounded-md px-4 py-2 font-semibold disabled:opacity-50 ${warning ? "bg-danger-soft text-danger enabled:hover:bg-danger enabled:hover:text-white" : "bg-brand text-white enabled:hover:brightness-95"} ${buttonClassName}`}
        >
          {busy ? pendingLabel : confirmLabel}
        </button>
      </div>
    </Dialog>
  );
}
