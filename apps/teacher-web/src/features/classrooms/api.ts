import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";

export type Classroom = {
  id: string;
  workspaceId: string;
  name: string;
  subject: string;
  gradeLevel: string | null;
  academicYear?: string | null;
  joinCode: string;
  status: "ACTIVE" | "ARCHIVED";
  createdAt: string;
  updatedAt: string;
  capacity?: number | null;
  joinCodeExpiresAt?: string | null;
  activeEnrollmentCount?: number;
};

export type CreateClassroomInput = {
  name: string;
  subject: string;
  gradeLevel?: string;
  academicYear?: string | null;
};

export async function listClassrooms(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
): Promise<Classroom[]> {
  return requestApi<Classroom[]>(baseUrl, "/api/v1/classrooms", {
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": workspaceId,
    },
  });
}

export async function createClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  input: CreateClassroomInput,
): Promise<Classroom> {
  return requestApi<Classroom>(baseUrl, "/api/v1/classrooms", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
      "X-Tenant-Id": tenantId,
    },
    body: JSON.stringify(input),
  });
}

export async function updateClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  input: CreateClassroomInput,
): Promise<Classroom> {
  return mutateClassroom(baseUrl, session, tenantId, `/api/v1/classrooms/${classroomId}`, {
    method: "PATCH",
    body: JSON.stringify(input),
  });
}

export async function archiveClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
): Promise<Classroom> {
  return mutateClassroom(baseUrl, session, tenantId, `/api/v1/classrooms/${classroomId}/archive`, {
    method: "POST",
  });
}

export async function cloneClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  name?: string,
): Promise<Classroom> {
  return mutateClassroom(baseUrl, session, tenantId, `/api/v1/classrooms/${classroomId}/clone`, {
    method: "POST",
    body: JSON.stringify({ name: name || null }),
  });
}

function mutateClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  path: string,
  request: { method: "POST" | "PATCH"; body?: string },
): Promise<Classroom> {
  return requestApi<Classroom>(baseUrl, path, {
    ...request,
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
      "X-Tenant-Id": tenantId,
    },
  });
}

export type EnrollmentPeriod = {
  startedAt: string;
  endedAt: string | null;
  endStatus: "REMOVED" | "WITHDRAWN" | null;
};
export type ClassroomStudent = {
  periods?: EnrollmentPeriod[];
  id: string;
  studentDisplayName?: string | null;
  studentMaskedEmail?: string | null;
  studentEmail: string | null;
  status: "ACTIVE" | "REMOVED" | "WITHDRAWN";
  joinedAt: string;
  statusChangedAt?: string | null;
};
export type ClassroomRosterPage = {
  items: ClassroomStudent[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};
export function listClassroomEnrollments(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  page = 0,
  size = 20,
): Promise<ClassroomRosterPage> {
  return requestApi<ClassroomRosterPage>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/enrollments?page=${page}&size=${size}`,
    {
      headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
    },
  );
}

export type JoinSettings = {
  classroomId: string;
  joinCode: string;
  capacity: number | null;
  joinCodeExpiresAt: string | null;
};
export type JoinPolicy = Pick<JoinSettings, "capacity" | "joinCodeExpiresAt">;
export function getJoinSettings(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
) {
  return requestApi<JoinSettings>(baseUrl, `/api/v1/classrooms/${classroomId}/join-settings`, {
    headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
  });
}
export function configureJoin(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  policy: JoinPolicy,
) {
  return requestApi<JoinSettings>(baseUrl, `/api/v1/classrooms/${classroomId}/join-settings`, {
    method: "PUT",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": tenantId,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(policy),
  });
}
export function rotateJoinCode(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
) {
  return requestApi<JoinSettings>(baseUrl, `/api/v1/classrooms/${classroomId}/join-code/rotate`, {
    method: "POST",
    headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
  });
}
export function removeStudent(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  enrollmentId: string,
) {
  return requestApi<unknown>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/enrollments/${enrollmentId}/remove`,
    {
      method: "POST",
      headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
    },
  );
}

export function restoreStudent(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  enrollmentId: string,
) {
  return requestApi<unknown>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/enrollments/${enrollmentId}/restore`,
    {
      method: "POST",
      headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
    },
  );
}

export function getClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
) {
  return requestApi<Classroom>(baseUrl, `/api/v1/classrooms/${classroomId}`, {
    headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
  });
}
