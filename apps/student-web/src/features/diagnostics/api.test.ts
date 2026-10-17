import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { diagnosticApi } from "./api";
const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2026-10-06T00:00:00Z",
  user: { id: "test-student", email: "student@example.test", avatarUrl: "", memberships: [] },
};
afterEach(() => vi.unstubAllGlobals());
it("submits only the answer map in the active workspace", async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(JSON.stringify({ success: true, data: { completedAt: "2026-10-17T00:00:00Z" } }), {
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("crypto", { randomUUID: () => "test-idempotency-key" });
  const answers = { "test-question": "B" };
  await expect(
    diagnosticApi(session, "test-workspace", "/test-diagnostic/submissions", { answers }),
  ).resolves.toEqual({ completedAt: "2026-10-17T00:00:00Z" });
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/diagnostics/test-diagnostic/submissions",
    expect.objectContaining({
      method: "POST",
      body: JSON.stringify({ answers }),
      headers: expect.objectContaining({
        "X-Tenant-Id": "test-workspace",
        Authorization: "Bearer test-access-token",
      }),
    }),
  );
});
