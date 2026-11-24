import { ApiError } from "@teachmate/api-client";
import { Button, Dialog } from "@teachmate/ui";
import { useRef, useState, type FormEvent } from "react";
import type { FeatureFlagDetail, FeatureFlagsApi } from "./api";
import { IconShield } from "./icons";
import { fieldClass, primaryButton, secondaryButton } from "./labels";

type Field = "key" | "name" | "description" | "reason";
const keyPattern = /^[A-Z][A-Z0-9_]{2,63}$/;

export function CreateFlagDialog({
  api,
  onClose,
  onCreated,
}: {
  api: FeatureFlagsApi;
  onClose: () => void;
  onCreated: (flag: FeatureFlagDetail) => void;
}) {
  const [values, setValues] = useState<Record<Field, string>>({
    key: "",
    name: "",
    description: "",
    reason: "",
  });
  const [errors, setErrors] = useState<Partial<Record<Field, string>>>({});
  const [failure, setFailure] = useState("");
  const [busy, setBusy] = useState(false);
  const locked = useRef(false);

  function validate() {
    const next: Partial<Record<Field, string>> = {};
    if (!keyPattern.test(values.key))
      next.key = "Mã cờ gồm 3–64 ký tự IN HOA, số hoặc gạch dưới, bắt đầu bằng chữ cái.";
    if (!values.name.trim()) next.name = "Tên cờ bắt buộc.";
    else if (values.name.length > 120) next.name = "Tên tối đa 120 ký tự.";
    if (values.description.length > 500) next.description = "Mô tả tối đa 500 ký tự.";
    if (!values.reason.trim()) next.reason = "Lý do bắt buộc.";
    else if (values.reason.length > 500) next.reason = "Lý do tối đa 500 ký tự.";
    return next;
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (locked.current) return;
    const invalid = validate();
    setErrors(invalid);
    setFailure("");
    if (Object.keys(invalid).length) return;
    locked.current = true;
    setBusy(true);
    try {
      const created = await api.create({
        key: values.key,
        name: values.name.trim(),
        ...(values.description.trim() ? { description: values.description.trim() } : {}),
        reason: values.reason.trim(),
      });
      onCreated(created);
    } catch (cause: unknown) {
      if (cause instanceof ApiError && cause.code === "FEATURE_FLAG_KEY_TAKEN") {
        setErrors({ key: "Mã cờ đã tồn tại." });
      } else if (cause instanceof ApiError && cause.fieldErrors.length) {
        const mapped: Partial<Record<Field, string>> = {};
        for (const item of cause.fieldErrors) {
          const name = item.field.replace(/^\//, "") as Field;
          if (name in values) mapped[name] = item.message;
        }
        setErrors(mapped);
        setFailure(cause.message);
      } else {
        setFailure(cause instanceof ApiError ? cause.message : "Không thể tạo cờ tính năng.");
      }
    } finally {
      locked.current = false;
      setBusy(false);
    }
  }

  function input(name: Field, label: string, hint?: string, multiline = false) {
    const errorId = `flag-${name}-error`;
    const props = {
      name,
      value: values[name],
      "aria-invalid": errors[name] ? true : undefined,
      "aria-describedby": errors[name] ? errorId : undefined,
      className: fieldClass,
      onChange: (event: { target: { value: string } }) =>
        setValues((current) => ({
          ...current,
          [name]: name === "key" ? event.target.value.toUpperCase() : event.target.value,
        })),
    };
    return (
      <label className="grid min-w-0 gap-1">
        <span className="text-sm font-semibold">{label}</span>
        {multiline ? (
          <textarea {...props} rows={3} />
        ) : (
          <input {...props} autoComplete="off" spellCheck={false} />
        )}
        {hint && !errors[name] && <span className="text-muted text-xs">{hint}</span>}
        {errors[name] && (
          <span id={errorId} className="text-danger text-xs">
            {errors[name]}
          </span>
        )}
      </label>
    );
  }

  return (
    <Dialog title="Tạo cờ tính năng" onClose={onClose} busy={busy}>
      <form noValidate onSubmit={(event) => void submit(event)}>
        <fieldset disabled={busy} className="grid min-w-0 gap-4">
          <p className="bg-brand-soft text-ink flex items-start gap-2 rounded-lg p-3 text-sm">
            <IconShield className="text-brand mt-0.5 size-4" />
            Cờ mới mặc định TẮT ở mọi môi trường.
          </p>
          {input("key", "Mã cờ", "Ví dụ: QUESTION_AI_IMPORT — chữ IN HOA, số, gạch dưới.")}
          {input("name", "Tên")}
          {input("description", "Mô tả (không bắt buộc)", undefined, true)}
          {input("reason", "Lý do", "Lý do được lưu vào lịch sử thay đổi.", true)}
          {failure && (
            <p role="alert" className="bg-danger-soft text-danger rounded-md p-2 text-sm">
              {failure}
            </p>
          )}
          <div className="flex flex-wrap justify-end gap-3">
            <button type="button" className={secondaryButton} onClick={onClose}>
              Hủy
            </button>
            <Button type="submit" className={primaryButton}>
              {busy ? "Đang tạo…" : "Tạo cờ"}
            </Button>
          </div>
        </fieldset>
      </form>
    </Dialog>
  );
}
