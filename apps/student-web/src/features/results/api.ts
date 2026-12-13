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
  };
}
