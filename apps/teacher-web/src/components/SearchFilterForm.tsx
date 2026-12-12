import { useId, type ReactNode, type SyntheticEvent } from "react";

export function SearchFilterForm({
  label,
  queryName,
  queryLabel,
  queryPlaceholder,
  defaultQuery,
  hasAdvancedFilters = false,
  onSubmit,
  onClear,
  resetValues = {},
  className = "",
  filtersClassName = "sm:grid-cols-2 xl:grid-cols-4",
  children,
}: {
  label: string;
  queryName: string;
  queryLabel: string;
  queryPlaceholder: string;
  defaultQuery?: string;
  hasAdvancedFilters?: boolean;
  onSubmit: (event: SyntheticEvent<HTMLFormElement, SubmitEvent>) => void;
  onClear: () => void;
  resetValues?: Record<string, string>;
  className?: string;
  filtersClassName?: string;
  children: ReactNode;
}) {
  const queryId = useId();
  return (
    <form
      aria-label={label}
      className={`border-line bg-paper rounded-2xl border p-4 shadow-sm ${className}`}
      onSubmit={onSubmit}
      onReset={(event) => {
        event.preventDefault();
        for (const field of Array.from(event.currentTarget.elements)) {
          if (field instanceof HTMLInputElement || field instanceof HTMLSelectElement) {
            field.value = resetValues[field.name] ?? "";
          }
        }
        onClear();
      }}
    >
      <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_auto]">
        <label className="sr-only" htmlFor={queryId}>
          {queryLabel}
        </label>
        <input
          className="border-line focus:border-brand min-w-0 rounded-xl border bg-transparent px-4 py-3 outline-none"
          defaultValue={defaultQuery}
          id={queryId}
          name={queryName}
          placeholder={queryPlaceholder}
        />
        <button
          className="bg-ink cursor-pointer rounded-xl px-6 py-3 font-semibold text-white"
          type="submit"
        >
          Tìm kiếm
        </button>
      </div>
      <details className="group mt-3" open={hasAdvancedFilters}>
        <summary className="text-brand cursor-pointer py-2 text-sm font-bold">
          Bộ lọc nâng cao
        </summary>
        <div className="hidden group-open:block">
          <div className={`mt-2 grid gap-3 ${filtersClassName}`}>{children}</div>
          <div className="mt-4 flex flex-wrap gap-3">
            <button
              className="bg-brand cursor-pointer rounded-xl px-5 py-3 text-sm font-semibold text-white"
              type="submit"
            >
              Áp dụng bộ lọc
            </button>
            <button
              className="border-line cursor-pointer rounded-xl border px-5 py-3 text-sm font-semibold"
              type="reset"
            >
              Xóa bộ lọc
            </button>
          </div>
        </div>
      </details>
    </form>
  );
}
