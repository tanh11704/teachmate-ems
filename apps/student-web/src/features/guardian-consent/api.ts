import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

export type ProcessingPurpose =
  | "CORE_ASSESSMENT"
  | "LEARNING_ANALYTICS"
  | "GUARDIAN_DISCLOSURE"
  | "RESEARCH"
  | "MODEL_TRAINING"
  | "OPTIONAL_TELEMETRY";

export type PolicyBasis = "CONSENT" | "INDEPENDENT_BASIS_APPROVED";
export type ConsentStatus = "ACTIVE" | "WITHDRAWN" | "DISPUTED" | "EXPIRED";

export type EligibilityReason =
  | "CONSENT_VALID"
  | "INDEPENDENT_BASIS"
  | "NOT_REQUIRED_BY_POLICY"
  | "POLICY_UNKNOWN"
  | "JURISDICTION_UNKNOWN"
  | "AGE_GROUP_UNKNOWN"
  | "CONSENT_MISSING"
  | "CONSENT_EXPIRED"
  | "CONSENT_WITHDRAWN"
  | "CONSENT_DISPUTED";

export type AgeGroupRule = {
  code: string;
  label: string;
  requiresGuardianConsent: boolean;
};

export type PurposeRule = {
  purpose: ProcessingPurpose;
  basis: PolicyBasis;
  consentTtlDays: number | null;
  retentionNote: string;
};

export type PolicyView = {
  id: string;
  jurisdiction: string;
  version: number;
  effectiveFrom: string;
  effectiveTo: string | null;
  ageGroups: AgeGroupRule[];
  purposes: PurposeRule[];
  relationshipAssertion: string;
};

export type EligibilityDecision = {
  eligible: boolean;
  reason: EligibilityReason;
  jurisdiction: string | null;
  policyId: string | null;
  policyVersion: number | null;
  purpose: ProcessingPurpose;
  effectiveFrom: string | null;
  effectiveTo: string | null;
  evaluatedAt: string;
};

export type GrantView = {
  id: string;
  studentId: string;
  guardianId: string;
  guardianLinkId: string;
  policyId: string;
  jurisdiction: string;
  policyVersion: number;
  purpose: ProcessingPurpose;
  status: ConsentStatus;
  appliesToCurrentPolicy: boolean;
  grantedAt: string;
  expiresAt: string | null;
  withdrawnAt: string | null;
  disputedAt: string | null;
  guardianEmailVerifiedAt: string | null;
  relationshipAssertion: string | null;
};

export type StudentConsentView = {
  enforcementActive: boolean;
  policy: PolicyView | null;
  ageGroupCode: string | null;
  decisions: EligibilityDecision[];
  grants: GrantView[];
};

export function studentConsentTenant(session: LoginSession) {
  return session.user.memberships.find(
    (m) => m.roles.includes("STUDENT") && m.permissions.includes("GUARDIAN_LINK_REQUEST"),
  )?.workspaceId;
}

function options(
  session: LoginSession,
  tenant: string,
  method: "GET" | "PUT" | "POST",
  body?: object,
): RequestInit {
  return {
    method,
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": tenant,
      "Content-Type": "application/json",
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  };
}

export function getStudentConsent(baseUrl: string, session: LoginSession, tenant: string) {
  return requestApi<StudentConsentView>(
    baseUrl,
    "/api/v1/consent/student",
    options(session, tenant, "GET"),
  );
}

export function declareStudentAgeGroup(
  baseUrl: string,
  session: LoginSession,
  tenant: string,
  policyId: string,
  ageGroupCode: string,
) {
  return requestApi<StudentConsentView>(
    baseUrl,
    "/api/v1/consent/student/age-group",
    options(session, tenant, "PUT", { policyId, ageGroupCode }),
  );
}

export function disputeStudentConsent(
  baseUrl: string,
  session: LoginSession,
  tenant: string,
  consentId: string,
  reason: string,
) {
  return requestApi<GrantView>(
    baseUrl,
    `/api/v1/consent/grants/${encodeURIComponent(consentId)}/disputes`,
    options(session, tenant, "POST", { reason: reason.trim() }),
  );
}
