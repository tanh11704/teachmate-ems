import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { assignedAssessmentApi } from "./api";

const session: LoginSession = {
  accessToken: "test-access",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "student", email: "test@example.invalid", avatarUrl: "", memberships: [] },
};

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

it("sends the selected status and page using the authenticated student tenant", async () => {
  vi.stubEnv("VITE_API_BASE_URL", "http://api.example.test");
  const emptyPage = {
    items: [],
    page: 2,
    size: 10,
    totalItems: 0,
    totalPages: 0,
    hasNext: false,
  };
  const fetch = vi.fn().mockResolvedValue(
    new Response(JSON.stringify({ success: true, data: emptyPage }), {
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetch);
  const { signal } = new AbortController();

  await expect(assignedAssessmentApi(session, "personal").list("DONE", 2, signal)).resolves.toEqual(
    emptyPage,
  );
  expect(fetch).toHaveBeenCalledExactlyOnceWith(
    "http://api.example.test/api/v1/student-assignments?status=DONE&page=2&size=10",
    {
      headers: { Authorization: "Bearer test-access", "X-Tenant-Id": "personal" },
      signal,
    },
  );
});

it.each([200, 201])("sends only assignmentId and accepts a %s attempt response", async (status) => {
  vi.stubEnv("VITE_API_BASE_URL", "http://api.example.test");
  const attempt = { attemptId: "attempt-id" };
  const fetch = vi.fn().mockResolvedValue(
    new Response(JSON.stringify({ success: true, data: attempt }), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetch);
  const { signal } = new AbortController();
  await expect(
    assignedAssessmentApi(session, "personal").start("assigned", signal),
  ).resolves.toEqual(attempt);
  expect(fetch).toHaveBeenCalledExactlyOnceWith("http://api.example.test/api/v1/attempts", {
    method: "POST",
    headers: {
      Authorization: "Bearer test-access",
      "X-Tenant-Id": "personal",
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ assignmentId: "assigned" }),
    signal,
  });
});
