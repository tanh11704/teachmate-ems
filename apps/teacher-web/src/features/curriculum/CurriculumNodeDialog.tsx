import type { ReactNode, SyntheticEvent } from "react";
import type { ApiFieldError } from "@teachmate/api-client";
import { Dialog } from "@teachmate/ui";
import { LEVELS, type CurriculumNode, type ParentOption } from "./nodeLabels";

export function CurriculumNodeDialog({
  node,
  parents,
  busy,
  error,
  fieldErrors,
  onCancel,
  onSave,
}: {
  node: CurriculumNode;
  parents: ParentOption[];
  busy: boolean;
  error: string;
  fieldErrors: ApiFieldError[];
  onCancel: () => void;
  onSave: (input: { name: string; description: string; parentId: string }) => void;
}) {
  const level = LEVELS[node.level];
  const isConcept = node.level === "CONCEPT";
  const parentLabel = isConcept ? "bài học" : "chương";
  const nameError = fieldErrors.find((item) => item.field === "/name");
  const descriptionError = fieldErrors.find((item) => item.field === "/description");
  function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    onSave({
      name: String(form.get("name") ?? ""),
      description: String(form.get("description") ?? ""),
      parentId: String(form.get("parentId") ?? ""),
    });
  }
  return (
    <Dialog title={`Sửa ${level.label} “${node.name}”`} onClose={onCancel} busy={busy}>
      <form onSubmit={submit}>
        {error && (
          <p className="bg-danger-soft text-danger rounded-md p-3" role="alert">
            {error}
          </p>
        )}
        <Field error={nameError} id="node-name" label={`Tên ${level.label}`}>
          <input
            aria-describedby={nameError ? "node-name-error" : undefined}
            aria-invalid={Boolean(nameError)}
            className={inputClass}
            defaultValue={node.name}
            id="node-name"
            maxLength={160}
            name="name"
            placeholder={level.example}
            required
          />
        </Field>
        {isConcept && (
          <Field
            error={descriptionError}
            hint="Giải thích ngắn để dễ hiểu khái niệm này. Có thể để trống."
            id="node-description"
            label="Mô tả"
          >
            <textarea
              aria-describedby={descriptionError ? "node-description-error" : undefined}
              aria-invalid={Boolean(descriptionError)}
              className={`${inputClass} min-h-24`}
              defaultValue={node.description ?? ""}
              id="node-description"
              maxLength={1000}
              name="description"
              placeholder="Ví dụ: Mệnh đề phủ định của P là mệnh đề “không phải P”."
            />
          </Field>
        )}
        {node.parentId && (
          <Field
            hint={`Chọn ${parentLabel} khác nếu muốn chuyển ${level.label} này sang đó. Giữ nguyên nếu không muốn chuyển.`}
            id="node-parent"
            label={`Nằm trong ${parentLabel}`}
          >
            <select
              className={inputClass}
              defaultValue={node.parentId}
              id="node-parent"
              name="parentId"
            >
              {parents.map((parent) => (
                <option key={parent.id} value={parent.id}>
                  {parent.label}
                </option>
              ))}
            </select>
          </Field>
        )}
        <div className="mt-7 flex flex-wrap justify-end gap-3">
          <button
            className="border-line hover:bg-app min-h-11 cursor-pointer rounded-md border px-4 font-semibold"
            onClick={onCancel}
            type="button"
          >
            Hủy
          </button>
          <button
            className="bg-brand min-h-11 cursor-pointer rounded-md px-4 font-semibold text-white enabled:hover:brightness-95 disabled:cursor-wait disabled:opacity-60"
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

function Field({
  id,
  label,
  hint,
  error,
  children,
}: {
  id: string;
  label: string;
  hint?: string;
  error?: ApiFieldError;
  children: ReactNode;
}) {
  return (
    <div className="mt-5">
      <label className="block text-sm font-semibold" htmlFor={id}>
        {label}
      </label>
      {hint && <p className="text-muted mt-1 text-sm">{hint}</p>}
      <div className="mt-2">{children}</div>
      {error && (
        <p className="text-danger mt-1 text-sm" id={`${id}-error`}>
          {error.message}
        </p>
      )}
    </div>
  );
}

const inputClass =
  "border-line bg-paper focus:border-brand w-full rounded-md border px-4 py-3 outline-none transition";
