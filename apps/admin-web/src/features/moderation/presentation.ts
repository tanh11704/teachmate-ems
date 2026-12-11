import { ApiError } from "@teachmate/api-client";
import type { Action, AppealStatus, CaseStatus, Category, Outcome } from "./api";

export { formatDay } from "../platform-admin/presentation";

export const categories: Record<Category, string> = {
  HARASSMENT: "Quấy rối",
  SPAM: "Spam",
  INAPPROPRIATE_CONTENT: "Nội dung không phù hợp",
  IMPERSONATION: "Mạo danh",
  OTHER: "Khác",
};

export const caseStatuses: Record<CaseStatus, string> = {
  OPEN: "Đang mở",
  RESOLVED: "Đã xử lý",
  DISMISSED: "Đã bỏ qua",
};

export const appealStatuses: Record<AppealStatus, string> = {
  OPEN: "Chờ xem xét",
  UPHELD: "Giữ nguyên",
  OVERTURNED: "Đã đảo quyết định",
};

export const actions: Record<Action, string> = {
  WARN: "Cảnh cáo",
  HIDE_AVATAR: "Ẩn ảnh đại diện",
  LOCK: "Khóa tài khoản",
  DISMISS: "Bỏ qua",
  REVERSE: "Đảo quyết định",
};

export const outcomes: Record<Outcome, string> = {
  UPHOLD: "Giữ nguyên quyết định",
  OVERTURN: "Đảo quyết định",
};

const date = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
});

export const formatTime = (value: string) => date.format(new Date(value));

export function failure(cause: unknown) {
  return cause instanceof ApiError
    ? { message: cause.message, status: cause.status, fields: cause.fieldErrors }
    : { message: "Không thể kết nối. Vui lòng thử lại.", status: 0, fields: [] };
}
