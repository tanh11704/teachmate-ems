import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";

export type FeatureCode = "QUESTION_IMPORT" | "ASSESSMENT_BLUEPRINT" | "AI_CONCEPT_MAPPING";
export type QuotaCode = "ACTIVE_STUDENTS" | "CLASSROOMS" | "TEACHER_SEATS";
export type QuotaUsageStatus = "OK" | "NEAR_LIMIT" | "REACHED" | "UNMEASURED";

export type EntitlementFeature = { code: FeatureCode; name: string; granted: boolean };

export type EntitlementQuota = {
  code: QuotaCode;
  name: string;
  limit: number | null;
  unlimited: boolean;
  used: number | null;
  measuredAt: string | null;
  usageStatus: QuotaUsageStatus;
};

export type Entitlement = {
  planCode: string;
  planName: string;
  version: number;
  effectiveFrom: string;
  source: "DEFAULT_PLAN" | "SUBSCRIPTION";
  features: EntitlementFeature[];
  quotas: EntitlementQuota[];
  measuredAt?: string | null;
};

export function getEntitlement(baseUrl: string, session: LoginSession, workspaceId: string) {
  return requestApi<Entitlement>(baseUrl, "/api/v1/subscription/entitlement", {
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": workspaceId,
    },
  });
}
