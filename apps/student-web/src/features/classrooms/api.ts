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
  status: "ACTIVE" | "REMOVED" | "WITHDRAWN";
  joinedAt: string;
  statusChangedAt?: string | null;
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
    },
    body: JSON.stringify(body),
  };
}

export type MyEnrollment = {
  id: string;
  classroomId: string;
  classroomName: string;
  subject: string;
  classroomStatus: "ACTIVE" | "ARCHIVED";
  status: "ACTIVE" | "REMOVED" | "WITHDRAWN";
  joinedAt: string;
  statusChangedAt?: string | null;
};
export type MyEnrollmentPage = {
  items: MyEnrollment[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};
export function myEnrollments(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  page: number,
) {
  return requestApi<MyEnrollmentPage>(
    baseUrl,
    `/api/v1/classrooms/my-enrollments?page=${page}&size=20`,
    { headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId } },
  );
}
export function withdrawEnrollment(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  id: string,
) {
  return requestApi<Enrollment>(baseUrl, `/api/v1/classrooms/my-enrollments/${id}/withdraw`, {
    method: "POST",
    headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
  });
}

export type ClassroomInvitation = {
  id: string;
  classroomId: string;
  classroomName: string;
  subject: string;
  createdAt: string;
  expiresAt: string;
};
export type ClassroomInvitationPage = {
  items: ClassroomInvitation[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};
export function myInvitations(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  page = 0,
  signal?: AbortSignal,
) {
  return requestApi<ClassroomInvitationPage>(
    baseUrl,
    `/api/v1/classrooms/my-invitations?page=${page}&size=20`,
    {
      signal,
      headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
    },
  );
}
export function acceptClassroomInvitation(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  invitationId: string,
  signal?: AbortSignal,
) {
  return requestApi<Enrollment>(
    baseUrl,
    `/api/v1/classrooms/my-invitations/${invitationId}/accept`,
    {
      method: "POST",
      signal,
      headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
    },
  );
}
