import { requestApi } from "@teachmate/api-client";
import type { AccountStatus } from "../platform-admin/api";

export type Category = "HARASSMENT" | "SPAM" | "INAPPROPRIATE_CONTENT" | "IMPERSONATION" | "OTHER";
export type CaseStatus = "OPEN" | "RESOLVED" | "DISMISSED";
export type AppealStatus = "OPEN" | "UPHELD" | "OVERTURNED";
export type Action = "WARN" | "HIDE_AVATAR" | "LOCK" | "DISMISS" | "REVERSE";
export type CaseAction = Exclude<Action, "REVERSE">;
export type Outcome = "UPHOLD" | "OVERTURN";

type Target = { id: string; displayName: string | null; status: AccountStatus | null };
type Moderator = { id: string; email: string | null };
type CaseSummary = {
  id: string;
  targetType: "ACCOUNT";
  target: Target;
  status: CaseStatus;
  reportCount: number;
  openedAt: string;
  resolvedAt: string | null;
  version: number;
};
export type CaseItem = CaseSummary & { topCategory: Category | null };
export type Decision = {
  id: string;
  action: Action;
  reason: string;
  moderator: Moderator;
  decidedAt: string;
  appealId: string | null;
};
export type Appeal = {
  id: string;
  caseId: string;
  decisionId: string;
  target: Target;
  action: Action;
  statement: string;
  status: AppealStatus;
  resolver: Moderator | null;
  resolutionReason: string | null;
  createdAt: string;
  resolvedAt: string | null;
};
export type CaseDetail = CaseSummary & {
  reports: { category: Category; description: string | null; createdAt: string }[];
  decisions: Decision[];
  appeals: Appeal[];
};
export type Page<T> = { items: T[]; nextCursor: string | null; hasMore: boolean };
type Query<T> = { status: T; limit?: number; cursor?: string };

function query(values: Record<string, string | number | undefined>) {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined) params.set(key, String(value));
  }
  return `?${params.toString()}`;
}

export function moderationApi(token: string) {
  function request<T>(path: string, body?: unknown, signal?: AbortSignal) {
    return requestApi<T>(
      import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
      `/api/v1/admin/moderation${path}`,
      {
        method: body === undefined ? "GET" : "POST",
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        signal,
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      },
    );
  }

  return {
    listCases: (filters: Query<CaseStatus>, signal?: AbortSignal) =>
      request<Page<CaseItem>>(`/cases${query(filters)}`, undefined, signal),
    caseDetail: (id: string, signal?: AbortSignal) =>
      request<CaseDetail>(`/cases/${encodeURIComponent(id)}`, undefined, signal),
    decide: (id: string, action: CaseAction, reason: string, expectedVersion: number) =>
      request<Decision>(`/cases/${encodeURIComponent(id)}/decisions`, {
        action,
        reason,
        expectedVersion,
      }),
    listAppeals: (filters: Query<AppealStatus>, signal?: AbortSignal) =>
      request<Page<Appeal>>(`/appeals${query(filters)}`, undefined, signal),
    resolve: (id: string, outcome: Outcome, reason: string) =>
      request<Appeal>(`/appeals/${encodeURIComponent(id)}/resolution`, { outcome, reason }),
  };
}

export type ModerationApi = ReturnType<typeof moderationApi>;
