import { ApiError, requestApi } from "./index";

export const reportCategories = {
  HARASSMENT: "Quấy rối",
  SPAM: "Spam",
  INAPPROPRIATE_CONTENT: "Nội dung không phù hợp",
  IMPERSONATION: "Mạo danh",
  OTHER: "Khác",
} as const;
export type ReportCategory = keyof typeof reportCategories;
export const moderationActions = {
  WARN: "Cảnh cáo",
  HIDE_AVATAR: "Ẩn ảnh đại diện",
  LOCK: "Khóa tài khoản",
  REVERSE: "Đảo quyết định",
} as const;
export const appealStatuses = {
  OPEN: "Chờ xem xét",
  UPHELD: "Giữ nguyên quyết định",
  OVERTURNED: "Đã đảo quyết định",
} as const;

export type PersonalAppeal = {
  id: string;
  status: keyof typeof appealStatuses;
  createdAt: string;
  resolvedAt: string | null;
};
export type PersonalDecision = {
  id: string;
  action: keyof typeof moderationActions;
  reason: string;
  decidedAt: string;
  appealDeadline: string | null;
  appeal: PersonalAppeal | null;
};
export type ModerationNotice = {
  id: string;
  title: string;
  body: string;
  createdAt: string;
  readAt: string | null;
};
type NoticesPage = { items: ModerationNotice[]; hasNext: boolean; page: number; size: number };
type Receipt = { id: string; status: "RECEIVED"; createdAt: string };

export function personalModerationApi(base: string, token: string) {
  function request<T>(path: string, method = "GET", body?: unknown, signal?: AbortSignal) {
    return requestApi<T>(base, `/api/v1${path}`, {
      method,
      signal,
      headers: {
        Authorization: `Bearer ${token}`,
        ...(body === undefined ? {} : { "Content-Type": "application/json" }),
      },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    });
  }
  const path = "/moderation/me";
  return {
    report: (targetId: string, category: ReportCategory, description: string) =>
      request<Receipt>("/abuse-reports", "POST", {
        targetType: "ACCOUNT",
        targetId,
        category,
        ...(description ? { description } : {}),
      }),
    decisions: (signal?: AbortSignal) =>
      request<PersonalDecision[]>(`${path}/decisions`, "GET", undefined, signal),
    appeal: (decisionId: string, statement: string) =>
      request<PersonalAppeal>(
        `${path}/decisions/${encodeURIComponent(decisionId)}/appeals`,
        "POST",
        { statement },
      ),
    notices: (page = 0, signal?: AbortSignal) =>
      request<NoticesPage>(`${path}/notices?page=${page}&size=20`, "GET", undefined, signal),
    readNotice: (id: string) =>
      request<ModerationNotice>(`${path}/notices/${encodeURIComponent(id)}/read`, "PUT"),
  };
}

export type PersonalModerationApi = ReturnType<typeof personalModerationApi>;

const timestamp = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
});
export const moderationTime = (value: string) => timestamp.format(new Date(value));

export function moderationProblem(cause: unknown, fallback: string) {
  if (!(cause instanceof ApiError)) return fallback;
  if (cause.code === "MODERATION_REPORT_DUPLICATE")
    return "Bạn đã báo cáo tài khoản này trong hồ sơ đang mở.";
  if (cause.code === "MODERATION_REPORT_RATE_LIMITED")
    return "Bạn đã gửi quá nhiều báo cáo. Vui lòng thử lại sau.";
  return cause.message || fallback;
}
