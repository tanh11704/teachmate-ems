import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { AssessmentPolicy } from "../assessments/api";
import type { QuestionType } from "../questions/api";

export type ScoringStatus = "GRADED" | "PENDING_MANUAL_REVIEW" | null;
export type ItemOutcome =
  "CORRECT" | "PARTIALLY_CORRECT" | "INCORRECT" | "UNANSWERED" | "PENDING_MANUAL_REVIEW";

export type ResultAnswer =
  { choiceKey: string } | { statements: Record<string, boolean> } | { text: string };

export type FeedbackRelease = {
  mode: AssessmentPolicy["feedbackReleaseMode"];
  releasedAt: string | null;
  releasedBy: string | null;
};

export type AssignmentAttemptSummary = {
  attemptId: string;
  student: { accountId: string; displayName: string | null };
  attemptNumber: number;
  submittedAt: string;
  scoringStatus: ScoringStatus;
  autoScore: number | null;
  maxScore: number | null;
  finalScore: number | null;
};

export type GraderItemResult = {
  position: number;
  questionId: string;
  questionVersion: number;
  type: QuestionType;
  rawAnswer: ResultAnswer | null;
  normalizedAnswer: string | null;
  outcome: ItemOutcome;
  score: number | null;
  maxScore: number;
  correctAnswer: ResultAnswer | null;
  gradingGuide: string | null;
};

export type AssignmentAttemptResult = AssignmentAttemptSummary & {
  assignmentId: string;
  scoreVersion: number | null;
  ruleset: string | null;
  items: GraderItemResult[];
};

export type AssignmentResults = {
  release: FeedbackRelease;
  attempts: AssignmentAttemptSummary[];
};

export function assignmentResultsApi(session: LoginSession, workspaceId: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": workspaceId };
  const path = (assessment: string, assignment: string) =>
    `/api/v1/assessments/${encodeURIComponent(assessment)}/assignments/${encodeURIComponent(assignment)}`;
  return {
    listAssignmentResults: (assessment: string, assignment: string, signal: AbortSignal) =>
      requestApi<AssignmentResults>(baseUrl, `${path(assessment, assignment)}/results`, {
        headers,
        signal,
        cache: "no-store",
      }),
    getAssignmentAttemptResult: (
      assessment: string,
      assignment: string,
      attempt: string,
      signal: AbortSignal,
    ) =>
      requestApi<AssignmentAttemptResult>(
        baseUrl,
        `${path(assessment, assignment)}/results/${encodeURIComponent(attempt)}`,
        {
          headers,
          signal,
          cache: "no-store",
        },
      ),
    releaseAssignmentFeedback: (assessment: string, assignment: string, signal: AbortSignal) =>
      requestApi<FeedbackRelease>(baseUrl, `${path(assessment, assignment)}/feedback-release`, {
        method: "POST",
        headers,
        signal,
      }),
  };
}

export type AssignmentResultsApi = ReturnType<typeof assignmentResultsApi>;
