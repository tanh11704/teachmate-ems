import { afterEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { plansApi } from "./api";

afterEach(() => vi.unstubAllGlobals());
it("uses shared client, encoded paths/query and contract write bodies without idempotency keys", async () => {
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: [] }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const api = plansApi("test-token");
  expect(await api.plans()).toEqual([]);
  await api.catalog();
  await api.plan("TEST/A");
  await api.defaults();
  await api.changes({ planCode: "TEST_A", cursor: "a/+", limit: 2 });
  const input = {
    terms: { features: [], quotas: [{ code: "CLASSROOMS", limit: null, unlimited: true }] },
    changeNote: "Cập nhật",
  };
  await api.create({ ...input, code: "TEST_A", name: "Gói thử", audience: "TEACHER" });
  await api.schedule("TEST_A", { ...input, expectedLatestVersion: 2 });
  await api.assignDefault("PERSONAL", "TEST_A");
  const calls = fetchMock.mock.calls as [string, RequestInit][];
  expect(calls.map(([url]) => new URL(url).pathname)).toEqual([
    "/api/v1/subscription/plans",
    "/api/v1/subscription/catalog",
    "/api/v1/subscription/plans/TEST%2FA",
    "/api/v1/subscription/default-plans",
    "/api/v1/subscription/plan-changes",
    "/api/v1/subscription/plans",
    "/api/v1/subscription/plans/TEST_A/versions",
    "/api/v1/subscription/default-plans/PERSONAL",
  ]);
  expect(Object.fromEntries(new URL(calls[4][0]).searchParams)).toEqual({
    planCode: "TEST_A",
    cursor: "a/+",
    limit: "2",
  });
  expect(JSON.parse(String(calls[6][1].body))).toEqual({ ...input, expectedLatestVersion: 2 });
  expect(JSON.parse(String(calls[7][1].body))).toEqual({ planCode: "TEST_A" });
  for (const [, init] of calls) {
    expect(init.headers).toMatchObject({ Authorization: "Bearer test-token" });
    expect(new Headers(init.headers).has("Idempotency-Key")).toBe(false);
  }
  expect(String(calls[5][1].body)).not.toContain("effectiveFrom");
});
it.each([401, 403, 409, 422])("preserves problem details for %s", async (status) => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      new Response(
        JSON.stringify({
          code: "TEST_ERROR",
          detail: "Không thể xử lý",
          errors: [{ field: "/terms", code: "INVALID", message: "Thiếu hạn mức" }],
        }),
        { status, headers: { "Content-Type": "application/problem+json" } },
      ),
    ),
  );
  await expect(plansApi("token").plans()).rejects.toMatchObject({
    status,
    code: "TEST_ERROR",
    fieldErrors: [{ field: "/terms", code: "INVALID", message: "Thiếu hạn mức" }],
  });
});
it("reports network errors through ApiError", async () => {
  vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("offline")));
  await expect(plansApi("token").plans()).rejects.toBeInstanceOf(ApiError);
});
