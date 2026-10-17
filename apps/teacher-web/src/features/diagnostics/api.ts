import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
export type DiagnosticItem = {
  id: string;
  content: string;
  concepts: string[];
  options: { key: string; content: string }[];
};
export type Diagnostic = {
  id: string;
  studentId: string;
  studentEmail: string;
  subject: string;
  concepts: string[];
  items: DiagnosticItem[];
  classroomId: string;
  scopeConfirmedBy: string;
  scopeConfirmedAt: string;
  evidence: { concept: string; samples: number; correct: number; reviewQuestionIds: string[] }[];
  completedAt: string | null;
};
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function diagnosticApi<T>(
  session: LoginSession,
  tenantId: string,
  path = "",
  body?: unknown,
  requestId?: string,
): Promise<T> {
  return requestApi<T>(baseUrl, `/api/v1/diagnostics${path}`, {
    method: body === undefined ? "GET" : "POST",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": tenantId,
      "Content-Type": "application/json",
      "Idempotency-Key": requestId ?? crypto.randomUUID(),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
}
