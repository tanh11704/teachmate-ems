import { useId } from "react";

export function CountedTextarea({
  label,
  value,
  limit,
  onChange,
  disabled,
  required,
  error,
}: {
  label: string;
  value: string;
  limit: number;
  onChange: (value: string) => void;
  disabled?: boolean;
  required?: boolean;
  error?: string;
}) {
  const id = useId();
  return (
    <div className="min-w-0">
      <label htmlFor={id} className="block text-sm font-semibold">
        {label}
      </label>
      <textarea
        id={id}
        value={value}
        maxLength={limit}
        rows={4}
        required={required}
        disabled={disabled}
        onChange={(event) => onChange(event.target.value)}
        aria-invalid={error ? true : undefined}
        aria-describedby={`${id}-count${error ? ` ${id}-error` : ""}`}
        className="border-line bg-paper focus-visible:ring-brand/30 mt-2 block w-full min-w-0 resize-y rounded-xl border p-3 text-sm focus-visible:ring-4 disabled:opacity-60"
      />
      <p id={`${id}-count`} className="text-muted mt-1 text-right text-xs">
        {value.length}/{limit} ký tự
      </p>
      {error && (
        <p role="alert" id={`${id}-error`} className="text-danger mt-1 text-sm">
          {error}
        </p>
      )}
    </div>
  );
}
