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
  scoreVersion?: number;
  keyVersion?: number;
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

export type QuestionFeedbackCategory =
  "WRONG_ANSWER_KEY" | "UNCLEAR_CONTENT" | "CONTENT_ERROR" | "OTHER";

export type QuestionFeedbackStatus = "OPEN" | "RESOLVED" | "DISMISSED";

export type QuestionFeedback = {
  feedbackId: string;
  attemptId: string;
  questionId: string;
  position: number;
  student: { accountId: string; displayName: string | null } | null;
  category: QuestionFeedbackCategory;
  comment: string;
  status: QuestionFeedbackStatus;
  createdAt: string;
  closedAt: string | null;
  closeNote: string | null;
  regradeId: string | null;
};

export type QuestionFeedbackList = {
  feedback: QuestionFeedback[];
};

export type RegradePreviewRow = {
  attemptId: string;
  student: { accountId: string; displayName: string | null };
  oldScore: number;
  newScore: number;
  oldStatus: Exclude<ScoringStatus, null>;
  newStatus: Exclude<ScoringStatus, null>;
  changed: boolean;
};

export type RegradePreview = {
  questionId: string;
  fromVersion: number;
  toVersion: number;
  oldKey: ResultAnswer;
  newKey: ResultAnswer;
  affectedCount: number;
  changedCount: number;
  unchangedCount: number;
  attempts: RegradePreviewRow[];
};

export type RegradeReceipt = {
  regradeId: string;
  assignmentId: string;
  publicationId: string;
  questionId: string;
  fromVersion: number;
  toVersion: number;
  reason: string;
  actorId: string;
  createdAt: string;
  affectedCount: number;
  changedCount: number;
  unchangedCount: number;
};

export type RegradeChange = {
  regradeId: string;
  attemptId: string;
  studentId: string;
  previousScoreVersion: number;
  scoreVersion: number;
  oldScore: number;
  newScore: number;
  oldStatus: Exclude<ScoringStatus, null>;
  newStatus: Exclude<ScoringStatus, null>;
};

export type RegradeHistoryEntry = {
  receipt: RegradeReceipt;
  actorDisplayName: string | null;
  changes: RegradeChange[];
};

export type RegradeHistory = {
  regrades: RegradeHistoryEntry[];
};

export function assignmentResultsApi(session: LoginSession, workspaceId: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": workspaceId };
  const jsonHeaders = { ...headers, "Content-Type": "application/json" };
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
    listQuestionFeedback: (assessment: string, assignment: string, signal: AbortSignal) =>
      requestApi<QuestionFeedbackList>(
        baseUrl,
        `${path(assessment, assignment)}/question-feedback`,
        {
          headers,
          signal,
          cache: "no-store",
        },
      ),
    dismissQuestionFeedback: (
      assessment: string,
      assignment: string,
      feedbackId: string,
      note: string | null,
      signal: AbortSignal,
    ) =>
      requestApi<QuestionFeedback>(
        baseUrl,
        `${path(assessment, assignment)}/question-feedback/${encodeURIComponent(feedbackId)}/dismissal`,
        {
          method: "POST",
          headers: jsonHeaders,
          body: JSON.stringify({ note }),
          signal,
        },
      ),
    previewRegrade: (
      assessment: string,
      assignment: string,
      payload: { questionId: string; correctedVersion: number },
      signal: AbortSignal,
    ) =>
      requestApi<RegradePreview>(baseUrl, `${path(assessment, assignment)}/regrade-previews`, {
        method: "POST",
        headers: jsonHeaders,
        body: JSON.stringify(payload),
        signal,
      }),
    regrade: (
      assessment: string,
      assignment: string,
      payload: { questionId: string; correctedVersion: number; reason: string },
      signal: AbortSignal,
    ) =>
      requestApi<RegradeReceipt>(baseUrl, `${path(assessment, assignment)}/regrades`, {
        method: "POST",
        headers: jsonHeaders,
        body: JSON.stringify(payload),
        signal,
      }),
    listRegrades: (assessment: string, assignment: string, signal: AbortSignal) =>
      requestApi<RegradeHistory>(baseUrl, `${path(assessment, assignment)}/regrades`, {
        headers,
        signal,
        cache: "no-store",
      }),
  };
}

export type AssignmentResultsApi = ReturnType<typeof assignmentResultsApi>;
