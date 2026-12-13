import { ApiError, requestApi, requestApiResult } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { TelemetrySendOptions } from "./telemetry/batcher";
import type { CbtTelemetryEvent } from "./telemetry/events";

export type AttemptAnswerReceipt = {
  questionId: string;
  version: number;
  updatedAt: string;
};

export type AnswerValue =
  { selectedKey: string } | { statements: Record<string, boolean> } | { text: string };

export type StudentAttemptAnswer = AttemptAnswerReceipt & AnswerValue;
export type SaveAnswerRequest = AnswerValue & { expectedVersion: number };

export function readAnswerConflict(error: unknown) {
  if (
    !(error instanceof ApiError) ||
    error.status !== 409 ||
    error.code !== "ANSWER_VERSION_CONFLICT"
  ) {
    return;
  }
  const current = error.problem.currentAnswer;
  if (
    !current ||
    typeof current !== "object" ||
    !("version" in current) ||
    typeof current.version !== "number" ||
    !Number.isSafeInteger(current.version) ||
    current.version < 0 ||
    !("answer" in current) ||
    !("savedAt" in current)
  ) {
    return;
  }
  return {
    version: current.version,
    answer: current.answer,
    savedAt: typeof current.savedAt === "string" ? current.savedAt : null,
  };
}

export type StudentAttemptItem = {
  position: number;
  questionId: string;
  type: "MULTIPLE_CHOICE" | "TRUE_FALSE" | "SHORT_ANSWER" | "ESSAY";
  content: string;
  options: { itemKey: string; content: string }[];
  shortAnswerMaxLength?: number | null;
  expectedTimeSeconds: number;
  answerVersion?: number;
  answer?: StudentAttemptAnswer | null;
};

export type StudentAttempt = {
  attemptId: string;
  assignmentId: string;
  attemptNumber: number;
  maxAttempts: number;
  status: "IN_PROGRESS" | "EXPIRED" | "SUBMITTED";
  submittedAt?: string;
  startedAt: string;
  deadline: string;
  serverTime: string;
  durationSeconds: number;
  title: string;
  assessmentType: "QUIZ" | "HOMEWORK" | "DIAGNOSTIC" | "MOCK" | "DRILL";
  items: StudentAttemptItem[];
  review?: AttemptReview;
};

export type AttemptReview = { open: boolean; flaggedQuestionIds: string[] };
export type AttemptSubmission = { key: string; answerVersions: Record<string, number> };
export type AttemptSubmissionReceipt = {
  attemptId: string;
  status: "SUBMITTED";
  submittedAt: string;
};

export function examSessionApi(session: LoginSession, tenantId: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": tenantId,
  };
  const attemptPath = (id: string) => `/api/v1/attempts/${encodeURIComponent(id)}`;
  const answerPath = (id: string, questionId: string) =>
    `${attemptPath(id)}/answers/${encodeURIComponent(questionId)}`;
  const updateReview = (path: string, enabled: boolean, signal: AbortSignal) =>
    requestApi<AttemptReview>(baseUrl, path, {
      method: "PUT",
      headers: { ...headers, "Content-Type": "application/json" },
      body: JSON.stringify({ enabled }),
      signal,
    });
  return {
    get: (attemptId: string, signal: AbortSignal) =>
      requestApi<StudentAttempt>(baseUrl, attemptPath(attemptId), {
        headers,
        signal,
        cache: "no-store",
      }),
    submit: (id: string, { key, answerVersions }: AttemptSubmission) =>
      requestApi<AttemptSubmissionReceipt>(baseUrl, `${attemptPath(id)}/submit`, {
        method: "POST",
        headers: { ...headers, "Content-Type": "application/json", "Idempotency-Key": key },
        body: JSON.stringify({ answerVersions }),
        signal: AbortSignal.timeout(10_000),
      }),
    setReviewOpen: (id: string, open: boolean, signal: AbortSignal) =>
      updateReview(`${attemptPath(id)}/reviews/current`, open, signal),
    setQuestionFlag: (id: string, questionId: string, flagged: boolean, signal: AbortSignal) =>
      updateReview(
        `${attemptPath(id)}/question-flags/${encodeURIComponent(questionId)}`,
        flagged,
        signal,
      ),
    saveAnswer: (attemptId: string, questionId: string, body: SaveAnswerRequest) =>
      requestApi<StudentAttemptAnswer>(baseUrl, answerPath(attemptId, questionId), {
        method: "PUT",
        headers: { ...headers, "Content-Type": "application/json" },
        body: JSON.stringify(body),
        signal: AbortSignal.timeout(10_000),
      }),
    clearAnswer: (attemptId: string, questionId: string, expectedVersion: number) =>
      requestApi<AttemptAnswerReceipt>(
        baseUrl,
        `${answerPath(attemptId, questionId)}?expectedVersion=${expectedVersion}`,
        {
          method: "DELETE",
          headers,
          signal: AbortSignal.timeout(10_000),
        },
      ),
    async sendTelemetryBatch(events: CbtTelemetryEvent[], { keepalive }: TelemetrySendOptions) {
      await requestApiResult<void>(baseUrl, "/api/v1/telemetry/batch", {
        method: "POST",
        headers: { ...headers, "Content-Type": "application/json" },
        body: JSON.stringify({ events }),
        keepalive,
      });
    },
  };
}

export type ExamAnswerApi = Pick<ReturnType<typeof examSessionApi>, "saveAnswer" | "clearAnswer">;
export type ExamReviewApi = Pick<
  ReturnType<typeof examSessionApi>,
  "setReviewOpen" | "setQuestionFlag"
>;
