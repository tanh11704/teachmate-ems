import { requestApi } from "@teachmate/api-client";

export type Audience = "TEACHER" | "CENTER" | "ENTERPRISE";
export type SubscriberKind = "PERSONAL" | "ORGANIZATION";
export type Catalog = { features: Entry[]; quotas: Entry[] };
type Entry = { code: string; name: string };
export type Terms = {
  features: string[];
  quotas: { code: string; limit: number | null; unlimited: boolean }[];
};
export type PlanSummary = {
  code: string;
  name: string;
  audience: Audience;
  currentVersion: number | null;
  latestVersion: number;
  isDefaultFor: SubscriberKind[];
};
export type PlanVersion = {
  version: number;
  effectiveFrom: string;
  status: "SCHEDULED" | "CURRENT" | "SUPERSEDED";
  terms: Terms;
  changeNote: string;
  createdBy: string;
  createdAt: string;
};
export type Plan = PlanSummary & { versions: PlanVersion[] };
export type VersionInput = { terms: Terms; effectiveFrom?: string; changeNote: string };
export type CreatePlanInput = VersionInput & { code: string; name: string; audience: Audience };
export type DefaultPlan = { subscriberKind: SubscriberKind; planCode: string };
export type ChangePage = {
  items: {
    id: string;
    planCode: string;
    changeType: "PLAN_CREATED" | "PLAN_VERSION_SCHEDULED" | "DEFAULT_PLAN_CHANGED";
    actorAccountId: string;
    changedAt: string;
    previousValue: Record<string, unknown> | null;
    newValue: Record<string, unknown>;
  }[];
  nextCursor: string | null;
  hasMore: boolean;
};

export function plansApi(token: string) {
  function request<T>(path: string, method = "GET", body?: unknown) {
    return requestApi<T>(
      import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
      `/api/v1/subscription${path}`,
      {
        method,
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      },
    );
  }
  return {
    catalog: () => request<Catalog>("/catalog"),
    plans: () => request<PlanSummary[]>("/plans"),
    plan: (code: string) => request<Plan>(`/plans/${encodeURIComponent(code)}`),
    create: (input: CreatePlanInput) => request<Plan>("/plans", "POST", input),
    schedule: (code: string, input: VersionInput & { expectedLatestVersion: number }) =>
      request<Plan>(`/plans/${encodeURIComponent(code)}/versions`, "POST", input),
    defaults: () => request<DefaultPlan[]>("/default-plans"),
    assignDefault: (kind: SubscriberKind, planCode: string) =>
      request<DefaultPlan>(`/default-plans/${kind}`, "PUT", { planCode }),
    changes: (query: { planCode?: string; cursor?: string; limit?: number } = {}) => {
      const params = new URLSearchParams();
      for (const [key, value] of Object.entries(query)) {
        if (value !== undefined) params.set(key, String(value));
      }
      return request<ChangePage>(`/plan-changes?${params}`);
    },
  };
}
