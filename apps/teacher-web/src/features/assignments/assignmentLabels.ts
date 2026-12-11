import type { AssessmentAssignment, AssignmentTargetType } from "./api";

export const targetLabels: Record<AssignmentTargetType, string> = {
  CLASSROOM: "Cả lớp",
  GROUP: "Nhóm",
  STUDENTS: "Từng học sinh",
};
export const targetHints: Record<AssignmentTargetType, string> = {
  CLASSROOM: "Mọi học sinh đang tham gia lớp lúc giao.",
  GROUP: "Một nhóm có tên, chọn từ danh sách lớp.",
  STUDENTS: "Chọn riêng từng học sinh.",
};
const tone = {
  brand: "border-brand/20 bg-brand-soft text-brand",
  neutral: "border-line bg-app text-ink",
  warning: "border-attention/50 bg-attention/15 text-ink",
};
export function targetBadge(assignment: Pick<AssessmentAssignment, "targetType" | "groupLabel">) {
  switch (assignment.targetType) {
    case "CLASSROOM":
      return { label: "Cả lớp", className: tone.brand };
    case "GROUP":
      return { label: `Nhóm · ${assignment.groupLabel ?? ""}`.trim(), className: tone.neutral };
    case "STUDENTS":
      return { label: "Cá nhân", className: tone.neutral };
  }
}
export const supplementaryBadge = { label: "Bổ sung", className: tone.warning };
export const studentName = (name?: string | null) => name?.trim() || "Chưa cập nhật tên";

export function time(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}
