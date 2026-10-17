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
