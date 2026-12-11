import type { AuditSource, AuditTrailFilter, DeliveryStatus } from "./api";

export { formatDate, messageOf } from "../audit/presentation";

export const sourceNames: Record<AuditSource, string> = {
  PLATFORM_ADMIN: "Quản trị nền tảng",
  ACCESS_CONTROL: "Phân quyền",
  MEMBERSHIP: "Thành viên",
  PLAN: "Gói dịch vụ",
  SUBSCRIPTION: "Đăng ký dịch vụ",
  ACTIVE_STUDENT: "Học sinh hoạt động",
  FEATURE_FLAG: "Cờ tính năng",
};

export const deliveryNames: Record<DeliveryStatus, string> = {
  PENDING: "Đang chờ gửi",
  FAILED: "Gửi lỗi, sẽ thử lại",
  PUBLISHED: "Đã gửi",
  DEAD_LETTERED: "Ngừng gửi lại",
};

export function changedFields(
  previous: Record<string, unknown> | null,
  next: Record<string, unknown>,
) {
  const keys = new Set([...Object.keys(previous ?? {}), ...Object.keys(next)]);
  return Array.from(keys)
    .map((key) => ({
      key,
      before: previous && Object.hasOwn(previous, key) ? previous[key] : undefined,
      after: Object.hasOwn(next, key) ? next[key] : undefined,
    }))
    .filter(({ before, after }) => JSON.stringify(before) !== JSON.stringify(after));
}

export function formatValue(value: unknown): string {
  if (value == null) return "—";
  return typeof value === "string" ? value : (JSON.stringify(value) ?? "—");
}

export function dayStart(date: string) {
  return date ? `${date}T00:00:00+07:00` : "";
}

export function nextDayStart(date: string) {
  if (!date) return "";
  const next = new Date(`${date}T00:00:00Z`);
  if (Number.isNaN(next.getTime())) return "";
  next.setUTCDate(next.getUTCDate() + 1);
  return dayStart(next.toISOString().slice(0, 10));
}

export function hasKey(filter: AuditTrailFilter | null) {
  return Boolean(
    filter?.correlationId?.trim() || filter?.targetId?.trim() || filter?.tenantId?.trim(),
  );
}
