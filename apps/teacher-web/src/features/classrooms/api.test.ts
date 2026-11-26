import type { LoginSession } from "@teachmate/auth";
import { afterEach, describe, expect, it, vi } from "vitest";
import { archiveClassroom, cloneClassroom, updateClassroom, listClassroomEnrollments } from "./api";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2026-09-25T15:00:00Z",
  user: {
    id: "account-1",
    email: "teacher@example.test",
    avatarUrl: "",
    memberships: [],
  },
};

const classroom = {
  id: "classroom-1",
  workspaceId: "workspace-1",
  name: "Toán 12A1",
  subject: "Toán học",
  gradeLevel: "Lớp 12",
  joinCode: "M4D57WLS",
  status: "ACTIVE" as const,
  createdAt: "2026-09-25T12:00:00Z",
  updatedAt: "2026-09-25T12:00:00Z",
};

afterEach(() => vi.unstubAllGlobals());

describe("classroom lifecycle API", () => {
  it.each([
    {
      action: "update",
      invoke: () =>
        updateClassroom("http://localhost:8080", session, "workspace-1", "classroom-1", {
          name: "Toán nâng cao 12A1",
          subject: "Toán học",
          gradeLevel: "Lớp 12",
        }),
      path: "/api/v1/classrooms/classroom-1",
      method: "PATCH",
      body: JSON.stringify({
        name: "Toán nâng cao 12A1",
        subject: "Toán học",
        gradeLevel: "Lớp 12",
      }),
    },
    {
      action: "archive",
      invoke: () =>
        archiveClassroom("http://localhost:8080", session, "workspace-1", "classroom-1"),
      path: "/api/v1/classrooms/classroom-1/archive",
      method: "POST",
      body: undefined,
    },
    {
      action: "clone",
      invoke: () =>
        cloneClassroom(
          "http://localhost:8080",
          session,
          "workspace-1",
          "classroom-1",
          "Bản sao Toán 12A1",
        ),
      path: "/api/v1/classrooms/classroom-1/clone",
      method: "POST",
      body: JSON.stringify({ name: "Bản sao Toán 12A1" }),
    },
  ])("sends a tenant-scoped $action request", async ({ invoke, path, method, body }) => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: () =>
        Promise.resolve({
          success: true,
          code: "REQUEST_SUCCEEDED",
          message: "Thành công.",
          data: classroom,
          meta: { timestamp: "2026-09-25T12:00:00Z", correlationId: "request-1" },
        }),
    });
    vi.stubGlobal("fetch", fetchMock);
    vi.stubGlobal("crypto", { randomUUID: () => "idempotency-key" });

    await expect(invoke()).resolves.toEqual(classroom);
    expect(fetchMock).toHaveBeenCalledWith(`http://localhost:8080${path}`, {
      method,
      headers: {
        Authorization: "Bearer test-access-token",
        "Content-Type": "application/json",
        "Idempotency-Key": "idempotency-key",
        "X-Tenant-Id": "workspace-1",
      },
      ...(body ? { body } : {}),
    });
  });
});

it("loads the teacher roster with the selected workspace and propagates access denial", async () => {
  const fetchMock = vi
    .fn()
    .mockImplementationOnce(() =>
      Promise.resolve(
        new Response(
          JSON.stringify({
            success: true,
            data: { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0, hasNext: false },
          }),
          {
            headers: { "Content-Type": "application/json" },
          },
        ),
      ),
    )
    .mockImplementationOnce(() =>
      Promise.resolve(
        new Response(
          JSON.stringify({
            code: "CLASSROOM_ACCESS_DENIED",
            detail: "Bạn không có quyền xem danh sách lớp.",
          }),
          { status: 403, headers: { "Content-Type": "application/problem+json" } },
        ),
      ),
    );
  vi.stubGlobal("fetch", fetchMock);
  await expect(
    listClassroomEnrollments("http://localhost:8080", session, "workspace-1", "classroom-1"),
  ).resolves.toMatchObject({ items: [], page: 0, totalItems: 0 });
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/classrooms/classroom-1/enrollments?page=0&size=20",
    { headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" } },
  );
  await expect(
    listClassroomEnrollments("http://localhost:8080", session, "workspace-1", "classroom-1"),
  ).rejects.toThrow("Bạn không có quyền xem danh sách lớp.");
});

it("updates join conditions without a consent field and scopes rotation/removal to the teacher workspace", async () => {
  const api = await import("./api");
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(
        JSON.stringify({
          success: true,
          data: {
            classroomId: "classroom-1",
            joinCode: "ABCD2345",
            capacity: 30,
            joinCodeExpiresAt: null,
          },
        }),
        { headers: { "Content-Type": "application/json" } },
      ),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  await api.configureJoin("http://localhost:8080", session, "workspace-1", "classroom-1", {
    capacity: 30,
    joinCodeExpiresAt: null,
  });
  await api.rotateJoinCode("http://localhost:8080", session, "workspace-1", "classroom-1");
  await api.removeStudent(
    "http://localhost:8080",
    session,
    "workspace-1",
    "classroom-1",
    "enrollment-1",
  );
  await api.restoreStudent(
    "http://localhost:8080",
    session,
    "workspace-1",
    "classroom-1",
    "enrollment-1",
  );
  expect(fetchMock.mock.calls[3][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/classroom-1/enrollments/enrollment-1/restore",
  );
  const request = fetchMock.mock.calls[0][1] as RequestInit;
  expect(request.method).toBe("PUT");
  expect(JSON.parse(String(request.body))).toEqual({ capacity: 30, joinCodeExpiresAt: null });
  expect(request.headers).toMatchObject({ "X-Tenant-Id": "workspace-1" });
  expect(fetchMock.mock.calls[1][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/classroom-1/join-code/rotate",
  );
  expect(fetchMock.mock.calls[2][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/classroom-1/enrollments/enrollment-1/remove",
  );
});

it("sends academicYear on create and metadata replacement", async () => {
  const api = await import("./api");
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: classroom }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("crypto", { randomUUID: () => "test-key" });
  await api.createClassroom("http://localhost:8080", session, "workspace-1", {
    name: "Lớp",
    subject: "Toán",
    academicYear: "2026-2027",
  });
  await api.updateClassroom("http://localhost:8080", session, "workspace-1", "classroom-1", {
    name: "Lớp",
    subject: "Toán",
    academicYear: null,
  });
  expect(JSON.parse(fetchMock.mock.calls[0][1].body).academicYear).toBe("2026-2027");
  expect(JSON.parse(fetchMock.mock.calls[1][1].body).academicYear).toBeNull();
});

it("uploads a CSV as FormData without Content-Type and commits only JSON row inputs", async () => {
  const api = await import("./api");
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: {} }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const file = new File(["email\nstudent@example.test"], "roster.csv", { type: "text/csv" });
  await api.previewRosterImport(
    "http://localhost:8080",
    session,
    "workspace-1",
    "classroom-1",
    file,
    "contact",
  );
  expect(fetchMock.mock.calls[0][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/classroom-1/roster-imports/preview",
  );
  const request = fetchMock.mock.calls[0][1] as RequestInit;
  expect(request.method).toBe("POST");
  expect(request.body).toBeInstanceOf(FormData);
  const form = request.body as FormData;
  expect((form.get("file") as File).name).toBe("roster.csv");
  expect(form.get("emailColumn")).toBe("contact");
  expect(request.headers).toEqual({
    Authorization: "Bearer test-access-token",
    "X-Tenant-Id": "workspace-1",
  });
  const rows = [{ rowNumber: 1, email: "student@example.test" }];
  await api.importRoster("http://localhost:8080", session, "workspace-1", "classroom-1", rows);
  expect(fetchMock.mock.calls[1][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/classroom-1/roster-imports",
  );
  expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ rows });
  expect(fetchMock.mock.calls[1][1].headers).toEqual({
    Authorization: "Bearer test-access-token",
    "X-Tenant-Id": "workspace-1",
    "Content-Type": "application/json",
  });
});

it("scopes collaborator management and the invitation inbox to the selected workspace", async () => {
  const api = await import("./api");
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: {} }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const base = "http://localhost:8080";
  const headers = { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" };
  await api.listCollaborators(base, session, "workspace-1", "classroom-1");
  await api.inviteCollaborator(base, session, "workspace-1", "classroom-1", {
    email: "co@example.test",
    role: "ASSISTANT",
  });
  await api.revokeCollaborator(base, session, "workspace-1", "classroom-1", "grant-1");
  await api.listCollaborationInvitations(base, session, "workspace-1");
  await api.acceptCollaborationInvitation(base, session, "workspace-1", "grant-1");
  await api.declineCollaborationInvitation(base, session, "workspace-1", "grant-2");
  const calls = fetchMock.mock.calls as Array<[string, RequestInit]>;
  expect(calls.map(([url, init]) => [url, init.method ?? "GET"])).toEqual([
    [`${base}/api/v1/classrooms/classroom-1/collaborators`, "GET"],
    [`${base}/api/v1/classrooms/classroom-1/collaborators`, "POST"],
    [`${base}/api/v1/classrooms/classroom-1/collaborators/grant-1/revoke`, "POST"],
    [`${base}/api/v1/classrooms/collaboration-invitations?page=0&size=20`, "GET"],
    [`${base}/api/v1/classrooms/collaboration-invitations/grant-1/accept`, "POST"],
    [`${base}/api/v1/classrooms/collaboration-invitations/grant-2/decline`, "POST"],
  ]);
  for (const [, init] of calls) expect(init.headers).toMatchObject(headers);
  expect(calls[1][1].headers).toMatchObject({ "Content-Type": "application/json" });
  expect(JSON.parse(String(calls[1][1].body))).toEqual({
    email: "co@example.test",
    role: "ASSISTANT",
  });
  expect(calls[2][1].body).toBeUndefined();
});

it("scopes every student group request to the workspace with the right method and path", async () => {
  const api = await import("./api");
  const fetchMock = vi.fn().mockImplementation((_url: string, init: RequestInit) =>
    Promise.resolve(
      init.method === "DELETE"
        ? new Response(null, { status: 204 })
        : new Response(JSON.stringify({ success: true, data: { id: "group-1", members: [] } }), {
            headers: { "Content-Type": "application/json" },
          }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const base = "http://localhost:8080";
  await api.listStudentGroups(base, session, "workspace-1", "classroom-1");
  await api.getStudentGroup(base, session, "workspace-1", "classroom-1", "group-1");
  await api.createStudentGroup(base, session, "workspace-1", "classroom-1", "Nhóm 1");
  await api.renameStudentGroup(base, session, "workspace-1", "classroom-1", "group-1", "Nhóm A");
  await api.addStudentGroupMembers(base, session, "workspace-1", "classroom-1", "group-1", [
    "enrollment-1",
  ]);
  await expect(
    api.removeStudentGroupMember(
      base,
      session,
      "workspace-1",
      "classroom-1",
      "group-1",
      "enrollment-1",
    ),
  ).resolves.toBeUndefined();
  const groups = `${base}/api/v1/classrooms/classroom-1/groups`;
  const auth = { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" };
  const json = { ...auth, "Content-Type": "application/json" };
  const calls = (fetchMock.mock.calls as Array<[string, RequestInit]>).map(([url, init]) => ({
    url,
    method: init.method ?? "GET",
    headers: init.headers,
    body: init.body,
  }));
  expect(calls).toEqual([
    { url: groups, method: "GET", headers: auth, body: undefined },
    { url: `${groups}/group-1`, method: "GET", headers: auth, body: undefined },
    { url: groups, method: "POST", headers: json, body: JSON.stringify({ name: "Nhóm 1" }) },
    {
      url: `${groups}/group-1`,
      method: "PATCH",
      headers: json,
      body: JSON.stringify({ name: "Nhóm A" }),
    },
    {
      url: `${groups}/group-1/members`,
      method: "POST",
      headers: json,
      body: JSON.stringify({ enrollmentIds: ["enrollment-1"] }),
    },
    {
      url: `${groups}/group-1/members/enrollment-1`,
      method: "DELETE",
      headers: auth,
      body: undefined,
    },
  ]);
});
