import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";

export type Classroom = {
  id: string;
  workspaceId: string;
  name: string;
  subject: string;
  gradeLevel: string | null;
  joinCode: string;
  status: "ACTIVE" | "ARCHIVED";
  createdAt: string;
  updatedAt: string;
};

export type CreateClassroomInput = {
  name: string;
  subject: string;
  gradeLevel?: string;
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

export type ClassroomStudent = {
  id: string;
  studentEmail: string;
  status: "ACTIVE";
  joinedAt: string;
};
export function listClassroomEnrollments(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
): Promise<ClassroomStudent[]> {
  return requestApi<ClassroomStudent[]>(baseUrl, `/api/v1/classrooms/${classroomId}/enrollments`, {
    headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
  });
}
