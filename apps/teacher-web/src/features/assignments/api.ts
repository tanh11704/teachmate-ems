import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

export type AssignmentKind = "STANDARD" | "SUPPLEMENTARY";
export type AssignmentTargetType = "CLASSROOM" | "GROUP" | "STUDENTS";
export type AssignmentRecipient = { enrollmentId: string; studentId: string };
export type AssessmentAssignment = {
  id: string;
  assessmentId: string;
  publicationId: string;
  classroomId: string;
  kind: AssignmentKind;
  targetType: AssignmentTargetType;
  groupLabel: string | null;
  opensAt: string;
  closesAt: string;
  recipientCount: number;
  recipients: AssignmentRecipient[];
  conceptIds: string[];
  conceptsConfirmedBy: string | null;
  conceptsConfirmedAt: string | null;
  assignedBy: string;
  assignedAt: string;
  lateJoinerEnrollmentIds: string[];
};
export type AssignmentDiagnosticScope = {
  assignmentId: string;
  assessmentId: string;
  publicationId: string;
  classroomId: string;
  recipientCount: number;
  conceptsConfirmedBy: string;
  conceptsConfirmedAt: string;
  questionCount: number;
  outOfScopeQuestionCount: number;
  uncoveredConceptIds: string[];
  concepts: {
    conceptId: string;
    name: string | null;
    subjectName: string | null;
    chapterName: string | null;
    lessonName: string | null;
    questionCount: number;
  }[];
};
/** Times are ISO 8601 UTC; studentIds are never sent, the server resolves enrollments. */
export type AssignAssessmentRequest = {
  publicationId: string;
  classroomId: string;
  targetType: AssignmentTargetType;
  enrollmentIds?: string[];
  groupLabel?: string;
  opensAt: string;
  closesAt: string;
  kind: AssignmentKind;
  conceptIds?: string[];
  conceptsConfirmed?: boolean;
};

export function assignmentApi(baseUrl: string, session: LoginSession, workspaceId: string) {
  const headers = {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": workspaceId,
    "Content-Type": "application/json",
  };
  const path = (assessmentId: string) =>
    `/api/v1/assessments/${encodeURIComponent(assessmentId)}/assignments`;
  const assignmentPath = (assessmentId: string, assignmentId: string) =>
    `${path(assessmentId)}/${encodeURIComponent(assignmentId)}`;
  return {
    list: (assessmentId: string) =>
      requestApi<AssessmentAssignment[]>(baseUrl, path(assessmentId), { headers }),
    get: (assessmentId: string, assignmentId: string) =>
      requestApi<AssessmentAssignment>(baseUrl, assignmentPath(assessmentId, assignmentId), {
        headers,
      }),
    diagnosticScope: (assessmentId: string, assignmentId: string, signal?: AbortSignal) =>
      requestApi<AssignmentDiagnosticScope>(
        baseUrl,
        `${assignmentPath(assessmentId, assignmentId)}/diagnostic-scope`,
        { headers, signal },
      ),
    assign: (assessmentId: string, assignmentId: string, body: AssignAssessmentRequest) =>
      requestApi<AssessmentAssignment>(baseUrl, assignmentPath(assessmentId, assignmentId), {
        method: "PUT",
        headers,
        body: JSON.stringify(body),
      }),
  };
}
