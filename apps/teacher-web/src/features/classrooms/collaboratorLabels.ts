import type { ClassroomAccessRole } from "./api";

export type BadgeKind = ClassroomAccessRole | "PENDING";

export const collaboratorBadges: Record<BadgeKind, { label: string; className: string }> = {
  OWNER: { label: "Chủ lớp", className: "bg-brand-soft text-brand" },
  CO_TEACHER: { label: "Đồng giáo viên", className: "bg-info/15 text-ink" },
  ASSISTANT: { label: "Trợ giảng", className: "bg-growth/15 text-ink" },
  WORKSPACE_ADMIN: { label: "Quản trị tổ chức", className: "bg-app text-muted" },
  PENDING: { label: "Chờ chấp nhận", className: "bg-attention/20 text-ink" },
};

export function roleLabel(role: BadgeKind) {
  return collaboratorBadges[role].label;
}

export function formatDateTime(value: string) {
  return new Date(value).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" });
}
