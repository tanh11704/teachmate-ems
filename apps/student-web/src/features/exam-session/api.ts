import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

export type StudentAttemptItem = {
  position: number;
  questionId: string;
  type: "MULTIPLE_CHOICE" | "TRUE_FALSE" | "SHORT_ANSWER" | "ESSAY";
  content: string;
  options: { itemKey: string; content: string }[];
  shortAnswerMaxLength?: number | null;
  expectedTimeSeconds: number;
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
  return {
    get: (attemptId: string, signal: AbortSignal) =>
      requestApi<StudentAttempt>(baseUrl, `/api/v1/attempts/${encodeURIComponent(attemptId)}`, {
        headers,
        signal,
      }),
  };
}
