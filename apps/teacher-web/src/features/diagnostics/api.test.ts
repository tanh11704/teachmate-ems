import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { diagnosticApi } from "./api";
const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2026-10-06T00:00:00Z",
  user: { id: "test-account", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
afterEach(() => vi.unstubAllGlobals());
it("sends teacher confirmation through the tenant-scoped API and surfaces scope errors", async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(
      JSON.stringify({
        type: "https://teachmate.example/problems/invalid_diagnostic_scope",
        status: 422,
        code: "INVALID_DIAGNOSTIC_SCOPE",
        detail: "Vui lòng xác nhận phạm vi đã dạy.",
      }),
      { status: 422, headers: { "Content-Type": "application/problem+json" } },
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("crypto", { randomUUID: () => "test-idempotency-key" });
  await expect(
    diagnosticApi(session, "test-workspace", "", { scopeConfirmed: false }),
  ).rejects.toThrow("Vui lòng xác nhận phạm vi đã dạy.");
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/diagnostics",
    expect.objectContaining({
      method: "POST",
      body: JSON.stringify({ scopeConfirmed: false }),
      headers: expect.objectContaining({
        "X-Tenant-Id": "test-workspace",
        Authorization: "Bearer test-access-token",
        "Idempotency-Key": "test-idempotency-key",
      }),
    }),
  );
});
