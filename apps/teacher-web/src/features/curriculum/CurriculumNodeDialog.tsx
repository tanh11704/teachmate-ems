import type { SyntheticEvent } from "react";
import type { ApiFieldError } from "@teachmate/api-client";
import { Dialog } from "@teachmate/ui";
import { LEVEL_LABELS, type CurriculumNode } from "./nodeLabels";

export function CurriculumNodeDialog({
  node,
  busy,
  error,
  fieldErrors,
  onCancel,
  onSave,
}: {
  node: CurriculumNode;
  busy: boolean;
  error: string;
  fieldErrors: ApiFieldError[];
  onCancel: () => void;
  onSave: (input: { name: string; description: string }) => void;
}) {
  const isConcept = node.level === "CONCEPT";
  function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    onSave({
      name: String(form.get("name") ?? ""),
      description: String(form.get("description") ?? ""),
    });
  }
  return (
    <Dialog title={`Sửa ${LEVEL_LABELS[node.level]}`} onClose={onCancel} busy={busy}>
      <form onSubmit={submit}>
        {error && (
          <p className="bg-danger-soft text-danger rounded-md p-3" role="alert">
            {error}
          </p>
        )}
        <NodeField
          defaultValue={node.name}
          fieldError={fieldErrors.find((item) => item.field === "/name")}
          label="Tên"
          maxLength={160}
          name="name"
          required
        />
        {isConcept && (
          <NodeField
            defaultValue={node.description ?? ""}
            fieldError={fieldErrors.find((item) => item.field === "/description")}
            label="Mô tả (không bắt buộc)"
            maxLength={1000}
            name="description"
          />
        )}
        <div className="mt-7 flex justify-end gap-3">
          <button
            className="border-line hover:bg-app cursor-pointer rounded-md border px-4 py-2.5 font-semibold"
            onClick={onCancel}
            type="button"
          >
            Hủy
          </button>
          <button
            className="bg-brand cursor-pointer rounded-md px-4 py-2.5 font-semibold text-white enabled:hover:brightness-95 disabled:opacity-60"
            disabled={busy}
            type="submit"
          >
            {busy ? "Đang lưu…" : "Lưu thay đổi"}
          </button>
        </div>
      </form>
    </Dialog>
  );
}

function NodeField({
  name,
  label,
  defaultValue,
  maxLength,
  required = false,
  fieldError,
}: {
  name: string;
  label: string;
  defaultValue: string;
  maxLength: number;
  required?: boolean;
  fieldError?: ApiFieldError;
}) {
  const id = `node-${name}`;
  return (
    <label className="mt-5 block text-sm font-semibold" htmlFor={id}>
      {label}
      <input
        aria-describedby={fieldError ? `${id}-error` : undefined}
        aria-invalid={Boolean(fieldError)}
        className="border-line bg-paper focus:border-brand mt-2 w-full rounded-md border px-4 py-3 font-normal outline-none transition"
        defaultValue={defaultValue}
        id={id}
        maxLength={maxLength}
        name={name}
        required={required}
      />
      {fieldError && (
        <span className="text-danger mt-1 block font-normal" id={`${id}-error`}>
          {fieldError.message}
        </span>
      )}
    </label>
  );
}
