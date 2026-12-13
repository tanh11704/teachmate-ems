import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { studentTwinApi, type StudentTwin } from "./api";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};

afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

it("reads the exact enrollment in the selected tenant with private no-store caching", async () => {
  vi.stubEnv("VITE_API_BASE_URL", "https://api.example.test");
  const profile: StudentTwin = {
    student: { accountId: "student", displayName: null },
    classroomId: "class/a",
    enrollmentId: "enrollment#b",
    policy: { version: "d13-unconfigured", configured: false },
    asOf: null,
    concepts: [],
  };
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(JSON.stringify({ success: true, data: profile }), {
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetchMock);
  const signal = new AbortController().signal;

  await expect(
    studentTwinApi(session, "workspace").getStudentTwin("class/a", "enrollment#b", signal),
  ).resolves.toEqual(profile);
  expect(fetchMock).toHaveBeenCalledWith(
    "https://api.example.test/api/v1/classrooms/class%2Fa/enrollments/enrollment%23b/student-twin",
    {
      cache: "no-store",
      headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace" },
      signal,
    },
  );
});
