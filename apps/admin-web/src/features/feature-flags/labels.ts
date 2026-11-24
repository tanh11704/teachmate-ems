import type { EvaluationSource, FlagChange, FlagEnvironment } from "./api";

export const environmentLabels: Record<FlagEnvironment, string> = {
  LOCAL: "Local",
  TEST: "Test",
  DEMO: "Demo",
  PRODUCTION: "Production",
};
export const sourceLabels: Record<EvaluationSource, string> = {
  TENANT_RULE: "Theo quy tắc tenant",
  ENVIRONMENT_RULE: "Theo quy tắc môi trường",
  DEFAULT_OFF: "Mặc định TẮT",
  FAIL_SAFE: "Chế độ an toàn (TẮT)",
};
export const changeTypeLabels: Record<FlagChange["changeType"], string> = {
  FLAG_CREATED: "Tạo cờ",
  RULE_SET: "Đặt quy tắc",
  RULE_CLEARED: "Bỏ quy tắc (kế thừa)",
};
export const vietnamTime = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  dateStyle: "short",
  timeStyle: "short",
});
export const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export const fieldClass =
  "border-line bg-paper w-full min-w-0 rounded-md border p-2 focus-visible:outline-2 focus-visible:outline-brand aria-[invalid=true]:border-danger";
export const primaryButton =
  "bg-brand inline-flex cursor-pointer items-center justify-center gap-2 rounded-md px-4 py-2 font-semibold text-white enabled:hover:brightness-95 disabled:opacity-50";
export const secondaryButton =
  "border-line inline-flex cursor-pointer items-center justify-center gap-2 rounded-md border px-4 py-2 font-semibold enabled:hover:bg-app disabled:opacity-50";
export const onBadge = "bg-success/10 text-success";
export const offBadge = "bg-app text-muted";
export const badge = "inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-bold";

export function describeValue(value: Record<string, unknown> | null) {
  if (!value) return "Chưa có quy tắc";
  if (value.state === "INHERIT") return "Kế thừa";
  if (typeof value.enabled === "boolean") return value.enabled ? "BẬT" : "TẮT";
  return "—";
}
