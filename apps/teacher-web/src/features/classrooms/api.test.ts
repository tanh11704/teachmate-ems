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
        new Response(JSON.stringify({ success: true, data: [] }), {
          headers: { "Content-Type": "application/json" },
        }),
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
  ).resolves.toEqual([]);
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/classrooms/classroom-1/enrollments",
    { headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" } },
  );
  await expect(
    listClassroomEnrollments("http://localhost:8080", session, "workspace-1", "classroom-1"),
  ).rejects.toThrow("Bạn không có quyền xem danh sách lớp.");
});
