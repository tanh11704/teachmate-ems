import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

export type StudentTwinMaturity = "NEW" | "INSUFFICIENT_DATA" | "EMERGING" | "ESTABLISHED";
export type StudentTwinEvidenceSource = "QUIZ" | "HOMEWORK" | "MOCK" | "DIAGNOSTIC" | "DRILL";
export type StudentTwinEvidenceQuality = "VALID" | "PENDING_MANUAL_REVIEW";

export type StudentTwinEvidence = {
  attemptId: string;
  assignmentId: string;
  sourceType: StudentTwinEvidenceSource;
  assignmentKind: "STANDARD" | "SUPPLEMENTARY";
  observedAt: string;
  itemCount: number;
  answeredCount: number;
  unansweredCount: number;
  pendingReviewCount: number;
  earnedScore: number;
  maxScore: number;
  quality: StudentTwinEvidenceQuality;
  policyVersion: string;
};

export type StudentTwinStatePoint = {
  asOf: string;
  maturity: StudentTwinMaturity;
  policyVersion: string;
  attemptCount: number;
};

export type StudentTwinConcept = {
  conceptId: string;
  name: string;
  subjectName: string;
  maturity: StudentTwinMaturity;
  masteryEstimate: number | null;
  attemptCount: number;
  validItemCount: number;
  lastObservedAt: string | null;
  sources: StudentTwinEvidenceSource[];
  history: StudentTwinStatePoint[];
  evidence: StudentTwinEvidence[];
};

export type StudentTwin = {
  student: { accountId: string; displayName: string | null };
  classroomId: string;
  enrollmentId: string;
  policy: { version: string; configured: boolean };
  asOf: string | null;
  concepts: StudentTwinConcept[];
};

export function studentTwinApi(session: LoginSession, workspaceId: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": workspaceId };
  return {
    getStudentTwin: (classroomId: string, enrollmentId: string, signal: AbortSignal) =>
      requestApi<StudentTwin>(
        baseUrl,
        `/api/v1/classrooms/${encodeURIComponent(classroomId)}/enrollments/${encodeURIComponent(enrollmentId)}/student-twin`,
        { headers, signal, cache: "no-store" },
      ),
  };
}
