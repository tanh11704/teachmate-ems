import type { AccessControlChangeType, Portal } from "../rbac/api";

export const changeTypeNames: Record<AccessControlChangeType, string> = {
  ROLE_CREATED: "Tạo vai trò",
  ROLE_UPDATED: "Cập nhật vai trò",
  ROLE_PERMISSIONS_REPLACED: "Thay đổi quyền của vai trò",
  ACCOUNT_OVERRIDES_REPLACED: "Thay đổi ngoại lệ quyền",
};
export function formatDate(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "short",
    timeStyle: "short",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}
export function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Đã có lỗi xảy ra. Vui lòng thử lại.";
}

const portalNames: Record<Portal, string> = {
  EDUCATOR: "Giáo viên",
  STUDENT: "Học sinh",
  PARENT: "Phụ huynh",
  ADMIN: "Quản trị",
};
export function snapshotValueLabel(
  field: "name" | "description" | "portal",
  value: string | null | undefined,
) {
  if (!value) return "—";
  return field === "portal" && value in portalNames ? portalNames[value as Portal] : value;
}
