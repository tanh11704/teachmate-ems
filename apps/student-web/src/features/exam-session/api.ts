import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

export type AttemptAnswerReceipt = {
  questionId: string;
  version: number;
  updatedAt: string;
};

export type StudentAttemptAnswer = AttemptAnswerReceipt &
  ({ selectedKey: string } | { statements: Record<string, boolean> } | { text: string });

export type SaveAnswerRequest =
  { selectedKey: string } | { statements: Record<string, boolean> } | { text: string };

export type StudentAttemptItem = {
  position: number;
  questionId: string;
  type: "MULTIPLE_CHOICE" | "TRUE_FALSE" | "SHORT_ANSWER" | "ESSAY";
  content: string;
  options: { itemKey: string; content: string }[];
  shortAnswerMaxLength?: number | null;
  expectedTimeSeconds: number;
  answer?: StudentAttemptAnswer | null;
};

export type StudentAttempt = {
  attemptId: string;
  assignmentId: string;
  attemptNumber: number;
  maxAttempts: number;
  status: "IN_PROGRESS" | "EXPIRED";
  startedAt: string;
  deadline: string;
  serverTime: string;
  durationSeconds: number;
  title: string;
  assessmentType: "QUIZ" | "HOMEWORK" | "DIAGNOSTIC" | "MOCK" | "DRILL";
  items: StudentAttemptItem[];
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
  return {
    get: (attemptId: string, signal: AbortSignal) =>
      requestApi<StudentAttempt>(baseUrl, attemptPath(attemptId), { headers, signal }),
    saveAnswer: (attemptId: string, questionId: string, body: SaveAnswerRequest) =>
      requestApi<StudentAttemptAnswer>(baseUrl, answerPath(attemptId, questionId), {
        method: "PUT",
        headers: { ...headers, "Content-Type": "application/json" },
        body: JSON.stringify(body),
      }),
    clearAnswer: (attemptId: string, questionId: string) =>
      requestApi<AttemptAnswerReceipt>(baseUrl, answerPath(attemptId, questionId), {
        method: "DELETE",
        headers,
      }),
  };
}

export type ExamAnswerApi = Pick<ReturnType<typeof examSessionApi>, "saveAnswer" | "clearAnswer">;
