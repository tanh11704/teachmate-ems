import { useId, useRef, useState, type KeyboardEvent, type SyntheticEvent } from "react";

/** Name field shown in place: Enter saves, Esc cancels; adding stays open for the next item. */
export function InlineName({
  label,
  initial = "",
  placeholder,
  submitLabel,
  keepOpen = false,
  busy,
  onSave,
  onDone,
}: {
  label: string;
  initial?: string;
  placeholder?: string;
  submitLabel: string;
  keepOpen?: boolean;
  busy: boolean;
  onSave: (name: string) => Promise<boolean>;
  onDone: () => void;
}) {
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [value, setValue] = useState(initial);
  const blank = !value.trim();

  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (blank || busy) return;
    if (!(await onSave(value))) return;
    if (!keepOpen) return onDone();
    setValue("");
    input.current?.focus();
  }
  function cancelOnEscape(event: KeyboardEvent<HTMLFormElement>) {
    if (event.key !== "Escape") return;
    event.preventDefault();
    onDone();
  }

  return (
    <form
      aria-label={label}
      className="border-brand/40 bg-brand-soft/40 mt-2 rounded-lg border p-3"
      onKeyDown={cancelOnEscape}
      onSubmit={(event) => void submit(event)}
    >
      <label className="block font-semibold" htmlFor={id}>
        {label}
      </label>
      <input
        autoFocus
        className="border-line bg-paper focus:border-brand mt-1 min-h-11 w-full rounded-md border px-3 outline-none"
        id={id}
        maxLength={160}
        onChange={(event) => setValue(event.target.value)}
        placeholder={placeholder}
        ref={input}
        value={value}
      />
      <p className="text-muted mt-1 text-sm">Nhấn Enter để lưu, Esc để hủy.</p>
      <div className="mt-2 flex flex-wrap gap-2">
        <button className={primaryButton} disabled={busy || blank} type="submit">
          {busy ? "Đang lưu…" : submitLabel}
        </button>
        <button className={secondaryButton} onClick={onDone} type="button">
          {keepOpen ? "Xong" : "Hủy"}
        </button>
      </div>
    </form>
  );
}

export const primaryButton =
  "bg-brand min-h-11 rounded-md px-4 font-semibold text-white enabled:hover:brightness-95 disabled:cursor-not-allowed disabled:opacity-50";
export const secondaryButton =
  "border-line bg-paper text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft min-h-11 rounded-md border px-4 font-semibold disabled:cursor-not-allowed disabled:opacity-50";
