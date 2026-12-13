import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { StudentAttempt, StudentAttemptItem } from "../exam-session/api";

export type FeedbackReleaseMode =
  "AFTER_WINDOW_CLOSE" | "AFTER_FINAL_SUBMISSION" | "MANUAL_RELEASE";
export type FeedbackDetailLevel = "SCORE_ONLY" | "SCORE_AND_CORRECTNESS" | "FULL_EXPLANATION";
export type ItemOutcome =
  "CORRECT" | "PARTIALLY_CORRECT" | "INCORRECT" | "UNANSWERED" | "PENDING_MANUAL_REVIEW";

export type ResultAnswer =
  { choiceKey: string } | { statements: Record<string, boolean> } | { text: string };

export type StudentItemResult = {
  position: number;
  questionId: string;
  type: StudentAttemptItem["type"];
  content: string;
  options: StudentAttemptItem["options"];
  studentAnswer: ResultAnswer | null;
  outcome: ItemOutcome;
  score: number;
  maxScore: number;
  correctAnswer?: ResultAnswer;
};

export type StudentAttemptResult = {
  attemptId: string;
  assignmentId: string;
  title: string;
  assessmentType: StudentAttempt["assessmentType"];
  attemptNumber: number;
  submittedAt: string;
  scoringStatus: "GRADED" | "PENDING_MANUAL_REVIEW" | null;
  feedback: {
    available: boolean;
    releaseMode: FeedbackReleaseMode;
    detailLevel: FeedbackDetailLevel | null;
    lockedReason: "PENDING_MANUAL_REVIEW" | "NOT_RELEASED" | null;
  };
  score?: { total: number; max: number };
  items?: StudentItemResult[];
  regradedAt?: string | null;
};

export type QuestionFeedbackCategory =
  "WRONG_ANSWER_KEY" | "UNCLEAR_CONTENT" | "CONTENT_ERROR" | "OTHER";

export type QuestionFeedbackStatus = "OPEN" | "RESOLVED" | "DISMISSED";

export type StudentQuestionFeedback = {
  feedbackId: string;
  attemptId: string;
  questionId: string;
  position: number;
  category: QuestionFeedbackCategory;
  comment: string;
  status: QuestionFeedbackStatus;
  createdAt: string;
  closedAt: string | null;
  closeNote: string | null;
  regradeId: string | null;
};

export type QuestionFeedbackList = {
  feedback: StudentQuestionFeedback[];
};

export function resultsApi(session: LoginSession, tenantId: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId };
  return {
    get: (attemptId: string, signal: AbortSignal) =>
      requestApi<StudentAttemptResult>(
        baseUrl,
        `/api/v1/attempts/${encodeURIComponent(attemptId)}/result`,
        {
          headers,
          signal,
          cache: "no-store",
        },
      ),
    listQuestionFeedback: (attemptId: string, signal: AbortSignal) =>
      requestApi<QuestionFeedbackList>(
        baseUrl,
        `/api/v1/attempts/${encodeURIComponent(attemptId)}/question-feedback`,
        {
          headers,
          signal,
          cache: "no-store",
        },
      ),
    submitQuestionFeedback: (
      attemptId: string,
      questionId: string,
      payload: { category: QuestionFeedbackCategory; comment: string },
      signal: AbortSignal,
    ) =>
      requestApi<StudentQuestionFeedback>(
        baseUrl,
        `/api/v1/attempts/${encodeURIComponent(attemptId)}/questions/${encodeURIComponent(questionId)}/feedback`,
        {
          method: "POST",
          headers: { ...headers, "Content-Type": "application/json" },
          body: JSON.stringify(payload),
          signal,
        },
      ),
  };
}
