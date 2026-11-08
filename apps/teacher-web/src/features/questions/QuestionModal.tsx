import { useEffect, useRef, type ReactNode } from "react";
import { Button } from "@teachmate/ui";
export function QuestionModal({
  label,
  children,
  onClose,
  busy = false,
  preserveFocusOnLabelChange = false,
}: {
  label: string;
  children: ReactNode;
  onClose: () => void;
  busy?: boolean;
  preserveFocusOnLabelChange?: boolean;
}) {
  const dialog = useRef<HTMLDivElement>(null);
  const returnFocus = useRef(document.activeElement);
  const close = useRef(onClose);
  useEffect(() => {
    close.current = () => {
      if (!busy) onClose();
    };
  }, [onClose, busy]);
  useEffect(() => {
    if (!preserveFocusOnLabelChange) dialog.current?.querySelector<HTMLElement>("button")?.focus();
  }, [label, preserveFocusOnLabelChange]);
  useEffect(() => {
    const previousFocus = returnFocus.current;
    const activeDialog = () =>
      Array.from(
        dialog.current?.querySelectorAll<HTMLElement>(
          'dialog[open], [role="dialog"], [role="alertdialog"]',
        ) ?? [],
      ).at(-1) ?? dialog.current;
    const focusable = () =>
      Array.from(
        activeDialog()?.querySelectorAll<HTMLElement>(
          'button:not(:disabled), input:not(:disabled), select:not(:disabled), textarea:not(:disabled), summary, a[href], math-field, [tabindex="0"]',
        ) ?? [],
      ).filter(
        (element) => !element.closest("details:not([open])") || element.tagName === "SUMMARY",
      );
    focusable()[0]?.focus();
    function closeOnEscape(event: KeyboardEvent) {
      if (activeDialog() !== dialog.current) return;
      if (event.key === "Escape" && activeDialog() === dialog.current) close.current();
      if (event.key === "Tab") {
        const elements = focusable();
        const first = elements[0];
        const last = elements.at(-1);
        if (
          event.shiftKey &&
          (document.activeElement === first || !activeDialog()?.contains(document.activeElement))
        ) {
          event.preventDefault();
          last?.focus();
        } else if (
          !event.shiftKey &&
          (document.activeElement === last || !activeDialog()?.contains(document.activeElement))
        ) {
          event.preventDefault();
          first?.focus();
        }
      }
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      if (previousFocus instanceof HTMLElement && previousFocus.isConnected) previousFocus.focus();
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, []);

  function activeLayerIsSelf() {
    return !dialog.current?.querySelector('dialog[open], [role="dialog"], [role="alertdialog"]');
  }
  return (
    <div
      ref={dialog}
      aria-label={label}
      aria-modal="true"
      className="bg-ink/45 fixed inset-0 z-50 grid place-items-center p-3 backdrop-blur-sm sm:p-6"
      onClick={(event) => {
        if (event.target === event.currentTarget && activeLayerIsSelf() && !busy) onClose();
      }}
      role="dialog"
    >
      <div className="bg-paper relative max-h-[calc(100dvh-1.5rem)] w-full max-w-4xl overflow-y-auto overscroll-contain rounded-2xl shadow-2xl sm:max-h-[calc(100dvh-3rem)]">
        <div className="border-line bg-paper sticky top-0 z-30 flex min-h-16 items-center justify-between border-b px-5 py-3 sm:px-7">
          <span className="text-muted text-sm font-bold">{label}</span>
          <Button
            aria-label={`Đóng ${label.toLocaleLowerCase("vi")}`}
            className="border-line hover:bg-brand-soft grid size-10 cursor-pointer place-items-center rounded-xl border bg-transparent text-2xl font-medium leading-none transition"
            disabled={busy}
            onClick={() => {
              if (activeLayerIsSelf()) close.current();
            }}
            type="button"
          >
            <span aria-hidden="true">×</span>
          </Button>
        </div>
        {children}
      </div>
    </div>
  );
}
