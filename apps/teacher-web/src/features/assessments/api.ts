import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

export type AssessmentPolicy = {
  durationSeconds: number;
  maxAttempts: number;
  feedbackMode: "HIDDEN" | "AFTER_SUBMIT" | "AFTER_WINDOW";
  shuffleQuestions: boolean;
  shuffleAnswers: boolean;
  opensAt: string;
  closesAt: string;
  reconnectGraceSeconds: number;
};
export type Assessment = {
  id: string;
  workspaceId: string;
  title: string;
  policySnapshot: {
    assessmentId: string;
    workspaceId: string;
    version: number;
    policy: AssessmentPolicy;
    createdBy: string;
    createdAt: string;
  };
};
export type PolicyPreview = {
  policy: AssessmentPolicy;
  serverTime: string;
  latestDeadline: string | null;
  canStart: boolean;
  blockedCode: string | null;
};
export function assessmentApi(baseUrl: string, session: LoginSession, workspaceId: string) {
  const headers = {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": workspaceId,
    "Content-Type": "application/json",
  };
  return {
    list: () => requestApi<Assessment[]>(baseUrl, "/api/v1/assessments", { headers }),
    configure: (id: string, title: string, expectedVersion: number, policy: AssessmentPolicy) =>
      requestApi<Assessment>(baseUrl, `/api/v1/assessments/${id}`, {
        method: "PUT",
        headers,
        body: JSON.stringify({ title, expectedVersion, policy }),
      }),
    preview: (policy: AssessmentPolicy) =>
      requestApi<PolicyPreview>(baseUrl, "/api/v1/assessments/policy-previews", {
        method: "POST",
        headers: { ...headers, "Idempotency-Key": crypto.randomUUID() },
        body: JSON.stringify(policy),
      }),
  };
}

// Inputs and display use the system's agreed timezone, independently of browser timezone.
export function fromVietnamTime(value: string): string {
  return new Date(`${value}${value.length === 16 ? ":00" : ""}+07:00`).toISOString();
}
export function toVietnamTime(value: string): string {
  return new Date(new Date(value).getTime() + 7 * 60 * 60 * 1000).toISOString().slice(0, 19);
}
