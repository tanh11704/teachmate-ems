import { afterEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { joinClassroom, previewClassroom } from "./api";
const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2026-10-17T12:00:00Z",
  user: { id: "student", email: "student@example.test", avatarUrl: "", memberships: [] },
};
afterEach(() => vi.unstubAllGlobals());
it("previews before confirming the selected classroom using the student's own tenant", async () => {
  const fetchMock = vi.fn().mockImplementation(
    () =>
      new Response(JSON.stringify({ success: true, data: { classroomId: "classroom" } }), {
        headers: { "Content-Type": "application/json" },
      }),
  );
  vi.stubGlobal("fetch", fetchMock);
  await previewClassroom("http://localhost:8080", session, "student-workspace", "ABCD2345");
  await joinClassroom(
    "http://localhost:8080",
    session,
    "student-workspace",
    "ABCD2345",
    "classroom",
  );
  expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
    "http://localhost:8080/api/v1/classrooms/join-preview",
    "http://localhost:8080/api/v1/classrooms/join",
  ]);
  const request = fetchMock.mock.calls[1][1] as RequestInit;
  expect(request.headers).toMatchObject({
    Authorization: "Bearer test-access-token",
    "X-Tenant-Id": "student-workspace",
  });
  expect(request.headers).not.toHaveProperty("Idempotency-Key");
  expect(JSON.parse(String(request.body))).toEqual({ code: "ABCD2345", classroomId: "classroom" });
});
it("shows the server's safe rejection message", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValue(
        new Response(
          JSON.stringify({ code: "CLASSROOM_FULL", detail: "Lớp học đã đủ số lượng học sinh." }),
          { status: 409, headers: { "Content-Type": "application/problem+json" } },
        ),
      ),
  );
  await expect(
    joinClassroom("http://localhost:8080", session, "student-workspace", "ABCD2345", "classroom"),
  ).rejects.toThrow("Lớp học đã đủ số lượng học sinh.");
});

it("lists and withdraws only through the student's authenticated context", async () => {
  const api = await import("./api");
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(
        JSON.stringify({
          success: true,
          data: { items: [], page: 2, size: 20, totalItems: 0, totalPages: 0, hasNext: false },
        }),
        { headers: { "Content-Type": "application/json" } },
      ),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  await api.myEnrollments("http://localhost:8080", session, "student-workspace", 2);
  await api.withdrawEnrollment(
    "http://localhost:8080",
    session,
    "student-workspace",
    "enrollment-1",
  );
  expect(fetchMock.mock.calls[0][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/my-enrollments?page=2&size=20",
  );
  expect(fetchMock.mock.calls[1][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/my-enrollments/enrollment-1/withdraw",
  );
  const request = fetchMock.mock.calls[1][1] as RequestInit;
  expect(request.headers).toMatchObject({
    "X-Tenant-Id": "student-workspace",
    Authorization: "Bearer test-access-token",
  });
  expect(request.body).toBeUndefined();
});

it("lists and accepts classroom invitations in the student's own workspace", async () => {
  const api = await import("./api");
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: {} }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  await api.myInvitations("http://localhost:8080", session, "student-workspace", 2);
  await api.acceptClassroomInvitation(
    "http://localhost:8080",
    session,
    "student-workspace",
    "invitation",
  );
  expect(fetchMock.mock.calls[0][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/my-invitations?page=2&size=20",
  );
  expect(fetchMock.mock.calls[1][0]).toBe(
    "http://localhost:8080/api/v1/classrooms/my-invitations/invitation/accept",
  );
  expect(fetchMock.mock.calls[1][1]).toMatchObject({
    method: "POST",
    headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "student-workspace" },
  });
});
