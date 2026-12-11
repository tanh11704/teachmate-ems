import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { StudentAttempt } from "../exam-session/api";

export type AssignmentFilter = "OPEN" | "UPCOMING" | "DONE";

export type StudentAssignment = {
  assignmentId: string;
  classroomId: string;
  classroomName: string;
  subject: string | null;
  title: string;
  assessmentType: StudentAttempt["assessmentType"];
  opensAt: string;
  closesAt: string;
  durationSeconds: number;
  maxAttempts: number;
  attemptsUsed: number;
  attemptsRemaining: number;
  status: "UPCOMING" | "OPEN" | "COMPLETED" | "MISSED";
  startable: boolean;
  resumable?: boolean;
};

export type StudentAssignmentPage = {
  items: StudentAssignment[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};

export function assignedAssessmentApi(session: LoginSession, tenantId: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": tenantId,
  };
  return {
    list: (status: AssignmentFilter, page: number, signal: AbortSignal) =>
      requestApi<StudentAssignmentPage>(
        baseUrl,
        `/api/v1/student-assignments?status=${status}&page=${page}&size=10`,
        { headers, signal },
      ),
    start: (assignmentId: string, signal?: AbortSignal) =>
      requestApi<StudentAttempt>(baseUrl, "/api/v1/attempts", {
        method: "POST",
        headers: { ...headers, "Content-Type": "application/json" },
        body: JSON.stringify({ assignmentId }),
        signal,
      }),
  };
}
