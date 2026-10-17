import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";
export type JoinPreview = {
  classroomId: string;
  name: string;
  subject: string;
  gradeLevel: string | null;
};
export type Enrollment = {
  id: string;
  classroomId: string;
  studentId: string;
  status: "ACTIVE";
  joinedAt: string;
};
export function previewClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  code: string,
) {
  return requestApi<JoinPreview>(
    baseUrl,
    "/api/v1/classrooms/join-preview",
    options(session, tenantId, { code }),
  );
}
export function joinClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  code: string,
  classroomId: string,
) {
  return requestApi<Enrollment>(
    baseUrl,
    "/api/v1/classrooms/join",
    options(session, tenantId, { code, classroomId }),
  );
}
function options(session: LoginSession, tenantId: string, body: object) {
  return {
    method: "POST",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": tenantId,
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify(body),
  };
}
