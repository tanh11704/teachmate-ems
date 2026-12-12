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

export type ChildConsentView = {
  studentId: string;
  studentDisplayName: string;
  enforcementActive: boolean;
  policy: PolicyView | null;
  grants: GrantView[];
};

export function parentConsentTenant(session: LoginSession) {
  return session.user.memberships.find(
    (m) => m.roles.includes("PARENT") && m.permissions.includes("CHILD_CONSENT_MANAGE"),
  )?.workspaceId;
}

function options(
  session: LoginSession,
  tenant: string,
  method: "GET" | "POST",
  body?: object,
  idempotencyKey?: string,
): RequestInit {
  return {
    method,
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": tenant,
      "Content-Type": "application/json",
      ...(method === "POST" ? { "Idempotency-Key": idempotencyKey ?? crypto.randomUUID() } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  };
}

export function getChildConsent(
  baseUrl: string,
  session: LoginSession,
  tenant: string,
  studentId: string,
) {
  return requestApi<ChildConsentView>(
    baseUrl,
    `/api/v1/consent/children/${encodeURIComponent(studentId)}`,
    options(session, tenant, "GET"),
  );
}

export function grantGuardianConsent(
  baseUrl: string,
  session: LoginSession,
  tenant: string,
  studentId: string,
  payload: {
    policyId: string;
    purposes: ProcessingPurpose[];
    relationshipAssertion: boolean;
  },
  idempotencyKey?: string,
) {
  return requestApi<GrantView[]>(
    baseUrl,
    `/api/v1/consent/children/${encodeURIComponent(studentId)}/grants`,
    options(session, tenant, "POST", payload, idempotencyKey),
  );
}

export function withdrawGuardianConsent(
  baseUrl: string,
  session: LoginSession,
  tenant: string,
  consentId: string,
  reason?: string,
) {
  return requestApi<GrantView>(
    baseUrl,
    `/api/v1/consent/grants/${encodeURIComponent(consentId)}/withdraw`,
    options(session, tenant, "POST", reason?.trim() ? { reason: reason.trim() } : {}),
  );
}

export function disputeGuardianConsent(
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
