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
  myRole?: ClassroomAccessRole;
  canManage?: boolean;
  canManageCollaborators?: boolean;
};

export type ClassroomAccessRole = "WORKSPACE_ADMIN" | "OWNER" | "CO_TEACHER" | "ASSISTANT";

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
  studentId?: string;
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

export type RosterImportPreviewRow = {
  rowNumber: number;
  email: string | null;
  maskedEmail: string | null;
  studentDisplayName: string | null;
  outcome: "INVITE" | "SKIP" | "FAIL";
  reasonCode: string;
  reason: string;
};
export type RosterImportPreview = {
  fileName: string;
  headers: string[];
  emailColumn: string;
  totalRows: number;
  rows: RosterImportPreviewRow[];
  summary: { create: number; skip: number; fail: number };
};
export type RosterImportReportRow = {
  rowNumber: number;
  maskedEmail: string | null;
  outcome: "INVITED" | "SKIPPED" | "FAILED";
  reasonCode: string;
  reason: string;
  invitationId?: string | null;
  expiresAt?: string | null;
};
export type RosterImportReport = {
  created: number;
  skipped: number;
  failed: number;
  rows: RosterImportReportRow[];
};
export function previewRosterImport(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  file: File,
  emailColumn?: string,
  signal?: AbortSignal,
) {
  const body = new FormData();
  body.append("file", file);
  if (emailColumn !== undefined) body.append("emailColumn", emailColumn);
  return requestApi<RosterImportPreview>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/roster-imports/preview`,
    {
      method: "POST",
      body,
      signal,
      headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
    },
  );
}
export function importRoster(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  rows: Array<{ rowNumber: number; email: string }>,
  signal?: AbortSignal,
) {
  return requestApi<RosterImportReport>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/roster-imports`,
    {
      method: "POST",
      body: JSON.stringify({ rows }),
      signal,
      headers: {
        Authorization: `Bearer ${session.accessToken}`,
        "X-Tenant-Id": tenantId,
        "Content-Type": "application/json",
      },
    },
  );
}

export type CollaboratorRole = "CO_TEACHER" | "ASSISTANT";
export type CollaboratorStatus = "PENDING" | "ACTIVE" | "DECLINED" | "REVOKED" | "EXPIRED";
export type CollaboratorIdentity = { displayName: string | null; maskedEmail: string | null };
export type ClassroomCollaborator = {
  id: string;
  classroomId: string;
  role: CollaboratorRole;
  status: CollaboratorStatus;
  displayName: string | null;
  maskedEmail: string | null;
  invitedAt: string;
  expiresAt: string;
  respondedAt: string | null;
};
export type ClassroomCollaboratorList = {
  owner: CollaboratorIdentity | null;
  items: ClassroomCollaborator[];
};
export type CollaborationInvitation = {
  id: string;
  classroomId: string;
  classroomName: string;
  subject: string;
  role: CollaboratorRole;
  invitedByDisplayName: string | null;
  invitedAt: string;
  expiresAt: string;
};
export type CollaborationInvitationPage = {
  items: CollaborationInvitation[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};

function tenantHeaders(session: LoginSession, tenantId: string) {
  return { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId };
}

export function listCollaborators(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
) {
  return requestApi<ClassroomCollaboratorList>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/collaborators`,
    { headers: tenantHeaders(session, tenantId) },
  );
}

export function inviteCollaborator(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  input: { email: string; role: CollaboratorRole },
) {
  return requestApi<ClassroomCollaborator>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/collaborators`,
    {
      method: "POST",
      headers: { ...tenantHeaders(session, tenantId), "Content-Type": "application/json" },
      body: JSON.stringify(input),
    },
  );
}

export function revokeCollaborator(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  collaboratorId: string,
) {
  return requestApi<ClassroomCollaborator>(
    baseUrl,
    `/api/v1/classrooms/${classroomId}/collaborators/${collaboratorId}/revoke`,
    { method: "POST", headers: tenantHeaders(session, tenantId) },
  );
}

export function listCollaborationInvitations(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  page = 0,
  size = 20,
) {
  return requestApi<CollaborationInvitationPage>(
    baseUrl,
    `/api/v1/classrooms/collaboration-invitations?page=${page}&size=${size}`,
    { headers: tenantHeaders(session, tenantId) },
  );
}

export function acceptCollaborationInvitation(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  collaboratorId: string,
) {
  return requestApi<ClassroomCollaborator>(
    baseUrl,
    `/api/v1/classrooms/collaboration-invitations/${collaboratorId}/accept`,
    { method: "POST", headers: tenantHeaders(session, tenantId) },
  );
}

export function declineCollaborationInvitation(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  collaboratorId: string,
) {
  return requestApi<ClassroomCollaborator>(
    baseUrl,
    `/api/v1/classrooms/collaboration-invitations/${collaboratorId}/decline`,
    { method: "POST", headers: tenantHeaders(session, tenantId) },
  );
}

export type StudentGroupSummary = {
  id: string;
  classroomId: string;
  name: string;
  memberCount: number;
  createdAt: string;
  updatedAt: string;
};
export type StudentGroupMember = {
  enrollmentId: string;
  studentId: string;
  studentDisplayName?: string | null;
  studentMaskedEmail?: string | null;
  studentEmail: string | null;
  enrollmentStatus: "ACTIVE" | "REMOVED" | "WITHDRAWN";
  addedAt: string;
};
export type StudentGroup = StudentGroupSummary & { members: StudentGroupMember[] };

function groupHeaders(session: LoginSession, tenantId: string, json = false) {
  return {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": tenantId,
    ...(json ? { "Content-Type": "application/json" } : {}),
  };
}
const groupsPath = (classroomId: string) => `/api/v1/classrooms/${classroomId}/groups`;

export function listStudentGroups(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  signal?: AbortSignal,
) {
  return requestApi<StudentGroupSummary[]>(baseUrl, groupsPath(classroomId), {
    headers: groupHeaders(session, tenantId),
    signal,
  });
}
export function getStudentGroup(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  groupId: string,
  signal?: AbortSignal,
) {
  return requestApi<StudentGroup>(baseUrl, `${groupsPath(classroomId)}/${groupId}`, {
    headers: groupHeaders(session, tenantId),
    signal,
  });
}
export function createStudentGroup(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  name: string,
  signal?: AbortSignal,
) {
  return requestApi<StudentGroup>(baseUrl, groupsPath(classroomId), {
    method: "POST",
    headers: groupHeaders(session, tenantId, true),
    body: JSON.stringify({ name }),
    signal,
  });
}
export function renameStudentGroup(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  groupId: string,
  name: string,
  signal?: AbortSignal,
) {
  return requestApi<StudentGroup>(baseUrl, `${groupsPath(classroomId)}/${groupId}`, {
    method: "PATCH",
    headers: groupHeaders(session, tenantId, true),
    body: JSON.stringify({ name }),
    signal,
  });
}
export function addStudentGroupMembers(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  groupId: string,
  enrollmentIds: string[],
  signal?: AbortSignal,
) {
  return requestApi<StudentGroup>(baseUrl, `${groupsPath(classroomId)}/${groupId}/members`, {
    method: "POST",
    headers: groupHeaders(session, tenantId, true),
    body: JSON.stringify({ enrollmentIds }),
    signal,
  });
}
export function removeStudentGroupMember(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  groupId: string,
  enrollmentId: string,
  signal?: AbortSignal,
) {
  return requestApi<void>(
    baseUrl,
    `${groupsPath(classroomId)}/${groupId}/members/${enrollmentId}`,
    { method: "DELETE", headers: groupHeaders(session, tenantId), signal },
  );
}
