import type { EntitlementQuota, QuotaUsageStatus } from "./api";

export const usageStatusLabels: Record<QuotaUsageStatus, string> = {
  OK: "Còn trong hạn mức",
  NEAR_LIMIT: "Sắp hết",
  REACHED: "Đã đạt giới hạn",
  UNMEASURED: "Chưa đo",
};

export const usageStatusTones: Record<QuotaUsageStatus, string> = {
  OK: "bg-emerald-50 text-emerald-700",
  NEAR_LIMIT: "bg-amber-50 text-amber-800",
  REACHED: "bg-danger-soft text-danger",
  UNMEASURED: "bg-app text-muted",
};

const dateTime = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
});
const dateOnly = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "long",
  timeZone: "Asia/Ho_Chi_Minh",
});

export function formatDateTime(value: string | null | undefined) {
  return value ? dateTime.format(new Date(value)) : "";
}

export function formatDate(value: string | null | undefined) {
  return value ? dateOnly.format(new Date(value)) : "";
}

/** A notice is shown only when the server measured usage and reported a warning. */
export function needsNotice(quota: EntitlementQuota | undefined): quota is EntitlementQuota {
  return Boolean(
    quota &&
    !quota.unlimited &&
    quota.used !== null &&
    quota.limit !== null &&
    (quota.usageStatus === "NEAR_LIMIT" || quota.usageStatus === "REACHED"),
  );
}

const remedies: Partial<Record<EntitlementQuota["code"], string>> = {
  CLASSROOMS: "lưu trữ bớt lớp không còn dùng",
  TEACHER_SEATS: "tạm ngưng bớt thành viên không còn hoạt động",
};

export function quotaMessage(quota: EntitlementQuota) {
  const usage = `${quota.used}/${quota.limit} ${quota.name.toLocaleLowerCase("vi-VN")}`;
  const remedy = remedies[quota.code] ?? "giải phóng bớt";
  return quota.usageStatus === "REACHED"
    ? `Bạn đã dùng hết ${usage} theo gói hiện tại. Hãy ${remedy} hoặc nâng cấp gói để thêm mới.`
    : `Bạn đã dùng ${usage}. Hạn mức sắp hết, hãy cân nhắc ${remedy} hoặc nâng cấp gói.`;
}

export function usagePercent(quota: EntitlementQuota) {
  if (quota.unlimited || quota.used === null || quota.limit === null) return 0;
  if (quota.limit === 0) return 100;
  return Math.min(100, Math.round((quota.used / quota.limit) * 100));
}
