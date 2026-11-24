import { ApiError } from "@teachmate/api-client";
import type {
  AccountStatus,
  MembershipStatus,
  PlatformAdminActionType,
  WorkspaceStatus,
  WorkspaceType,
} from "./api";

export const accountStatusNames: Record<AccountStatus, string> = {
  ACTIVE: "Đang hoạt động",
  SUSPENDED: "Đã khóa",
  PENDING_VERIFICATION: "Chờ xác minh",
  DISABLED: "Đã vô hiệu",
};
export const workspaceStatusNames: Record<WorkspaceStatus, string> = {
  ACTIVE: "Đang hoạt động",
  SUSPENDED: "Đã khóa",
};
export const workspaceTypeNames: Record<WorkspaceType, string> = {
  PERSONAL: "Cá nhân",
  ORGANIZATION: "Tổ chức",
  PLATFORM: "Nền tảng",
  ACCOUNT: "Hồ sơ tài khoản",
};
export const membershipStatusNames: Record<MembershipStatus, string> = {
  INVITED: "Đã mời",
  ACTIVE: "Hoạt động",
  SUSPENDED: "Tạm ngưng",
  LEFT: "Đã rời",
};
export const actionTypeNames: Record<PlatformAdminActionType, string> = {
  ACCOUNT_LOCKED: "Khóa tài khoản",
  ACCOUNT_UNLOCKED: "Mở khóa tài khoản",
  TENANT_LOCKED: "Khóa tenant",
  TENANT_UNLOCKED: "Mở khóa tenant",
};
const roleNames: Record<string, string> = {
  SYSTEM_ADMIN: "Quản trị hệ thống",
  ORG_OWNER: "Chủ tổ chức",
  ORG_MANAGER: "Quản lý tổ chức",
  TEACHER: "Giáo viên",
  REVIEWER: "Người duyệt",
  STUDENT: "Học sinh",
  PARENT: "Phụ huynh",
};
export const roleName = (code: string) => roleNames[code] ?? code;

export function statusName(value: string) {
  return (
    (accountStatusNames as Record<string, string>)[value] ??
    (membershipStatusNames as Record<string, string>)[value] ??
    value
  );
}

/** Token classes for status badges; unknown values fall back to neutral. */
export function statusTone(status: string) {
  if (status === "ACTIVE") return "bg-success/10 text-success";
  if (status === "SUSPENDED") return "bg-danger-soft text-danger";
  if (status === "PENDING_VERIFICATION" || status === "INVITED") return "bg-attention/15 text-ink";
  return "bg-app text-muted";
}

/** Only PERSONAL and ORGANIZATION workspaces can be locked (whitelist, mirrors the backend). */
export const isLockableWorkspaceType = (type: WorkspaceType) =>
  type === "PERSONAL" || type === "ORGANIZATION";

export const workspaceLockBlockedMessage =
  "Không thể khóa loại không gian làm việc này; hãy khóa tài khoản nếu cần.";

export function formatDate(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "short",
    timeStyle: "short",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}
export function formatDay(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "short",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}

export function messageOf(reason: unknown, fallback = "Đã có lỗi xảy ra. Vui lòng thử lại.") {
  return reason instanceof ApiError ? reason.message : fallback;
}
export const isForbidden = (reason: unknown) => reason instanceof ApiError && reason.status === 403;
