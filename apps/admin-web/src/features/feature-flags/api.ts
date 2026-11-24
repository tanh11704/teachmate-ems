import { requestApi } from "@teachmate/api-client";

export const flagEnvironments = ["LOCAL", "TEST", "DEMO", "PRODUCTION"] as const;
export type FlagEnvironment = (typeof flagEnvironments)[number];
export type FlagState = "ON" | "OFF" | "INHERIT";
export type EvaluationSource = "TENANT_RULE" | "ENVIRONMENT_RULE" | "DEFAULT_OFF" | "FAIL_SAFE";
export type FeatureFlagSummary = {
  key: string;
  name: string;
  description: string | null;
  revision: number;
  currentEnvironment: FlagEnvironment | null;
  currentEnvironmentEnabled: boolean;
  environmentRuleCount: number;
  tenantRuleCount: number;
};
export type FlagRule = {
  environment: FlagEnvironment;
  tenantId: string | null;
  enabled: boolean;
  updatedBy: string;
  updatedAt: string;
};
export type FeatureFlagDetail = {
  key: string;
  name: string;
  description: string | null;
  revision: number;
  currentEnvironment: FlagEnvironment | null;
  rules: FlagRule[];
  createdBy: string;
  createdAt: string;
};
export type FlagEvaluation = {
  key: string;
  enabled: boolean;
  source: EvaluationSource;
  environment: FlagEnvironment | null;
};
export type CreateFlagInput = {
  key: string;
  name: string;
  description?: string;
  reason: string;
};
export type SetRuleInput = {
  expectedRevision: number;
  environment: FlagEnvironment;
  tenantId?: string;
  state: FlagState;
  reason: string;
};
export type FlagChange = {
  id: string;
  actorAccountId: string;
  changeType: "FLAG_CREATED" | "RULE_SET" | "RULE_CLEARED";
  flagKey: string;
  previousValue: Record<string, unknown> | null;
  newValue: Record<string, unknown>;
  environment: FlagEnvironment | null;
  tenantId: string | null;
  reason: string;
  changedAt: string;
};
export type ChangePage = { items: FlagChange[]; nextCursor: string | null; hasMore: boolean };

function query(values: Record<string, string | number | undefined>) {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined && value !== "") params.set(key, String(value));
  }
  const text = params.toString();
  return text ? `?${text}` : "";
}

export function featureFlagsApi(token: string) {
  function request<T>(path: string, method = "GET", body?: unknown) {
    return requestApi<T>(
      import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
      `/api/v1/feature-flags${path}`,
      {
        method,
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      },
    );
  }
  const path = (key: string) => `/${encodeURIComponent(key)}`;
  return {
    list: () => request<FeatureFlagSummary[]>(""),
    get: (key: string) => request<FeatureFlagDetail>(path(key)),
    create: (input: CreateFlagInput) => request<FeatureFlagDetail>("", "POST", input),
    setRule: (key: string, input: SetRuleInput) =>
      request<FeatureFlagDetail>(`${path(key)}/rules`, "PUT", input),
    changes: (values: { flagKey?: string; cursor?: string; limit?: number } = {}) =>
      request<ChangePage>(`/changes${query(values)}`),
    evaluate: (key: string, tenantId?: string) =>
      request<FlagEvaluation>(`${path(key)}/evaluation${query({ tenantId })}`),
  };
}

export type FeatureFlagsApi = ReturnType<typeof featureFlagsApi>;
