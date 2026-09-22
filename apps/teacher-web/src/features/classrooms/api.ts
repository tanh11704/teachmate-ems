import type { LoginSession } from "@teachmate/auth";

export type Classroom = {
  id: string;
  workspaceId: string;
  name: string;
  subject: string;
  gradeLevel: string | null;
  joinCode: string;
  status: "ACTIVE" | "ARCHIVED";
  createdAt: string;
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
  const response = await fetch(`${baseUrl}/api/v1/classrooms`, {
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": workspaceId,
    },
  });
  if (!response.ok) throw new Error("Không thể tải danh sách lớp học.");
  return (await response.json()) as Classroom[];
}

export async function createClassroom(
  baseUrl: string,
  session: LoginSession,
  tenantId: string,
  input: CreateClassroomInput,
): Promise<Classroom> {
  const response = await fetch(`${baseUrl}/api/v1/classrooms`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
      "X-Tenant-Id": tenantId,
    },
    body: JSON.stringify(input),
  });
  if (!response.ok) throw new Error("Không thể tạo lớp học. Vui lòng kiểm tra lại thông tin.");
  return (await response.json()) as Classroom;
}
