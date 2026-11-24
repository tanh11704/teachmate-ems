import { afterEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { featureFlagsApi } from "./api";

afterEach(() => vi.unstubAllGlobals());

it("builds feature flag URLs, methods and bodies through the shared client", async () => {
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: [] }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const api = featureFlagsApi("test-token");
  expect(await api.list()).toEqual([]);
  await api.get("TEST/FLAG");
  await api.create({ key: "TEST_FLAG", name: "Cờ thử", reason: "Thử nghiệm" });
  await api.setRule("TEST_FLAG", {
    expectedRevision: 2,
    environment: "TEST",
    state: "ON",
    reason: "Bật thử",
  });
  await api.changes({ flagKey: "TEST_FLAG", cursor: "a/+", limit: 5 });
  await api.evaluate("TEST_FLAG", "11111111-1111-1111-1111-111111111111");
  await api.evaluate("TEST_FLAG");
  const calls = fetchMock.mock.calls as [string, RequestInit][];
  expect(calls.map(([url, init]) => `${init.method} ${new URL(url).pathname}`)).toEqual([
    "GET /api/v1/feature-flags",
    "GET /api/v1/feature-flags/TEST%2FFLAG",
    "POST /api/v1/feature-flags",
    "PUT /api/v1/feature-flags/TEST_FLAG/rules",
    "GET /api/v1/feature-flags/changes",
    "GET /api/v1/feature-flags/TEST_FLAG/evaluation",
    "GET /api/v1/feature-flags/TEST_FLAG/evaluation",
  ]);
  expect(Object.fromEntries(new URL(calls[4][0]).searchParams)).toEqual({
    flagKey: "TEST_FLAG",
    cursor: "a/+",
    limit: "5",
  });
  expect(new URL(calls[5][0]).searchParams.get("tenantId")).toBe(
    "11111111-1111-1111-1111-111111111111",
  );
  expect(new URL(calls[6][0]).search).toBe("");
  expect(JSON.parse(String(calls[2][1].body))).toEqual({
    key: "TEST_FLAG",
    name: "Cờ thử",
    reason: "Thử nghiệm",
  });
  expect(JSON.parse(String(calls[3][1].body))).toEqual({
    expectedRevision: 2,
    environment: "TEST",
    state: "ON",
    reason: "Bật thử",
  });
  for (const [, init] of calls)
    expect(init.headers).toMatchObject({ Authorization: "Bearer test-token" });
});

it.each([403, 404, 409, 422])("preserves problem details for %s", async (status) => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      new Response(
        JSON.stringify({
          code: "FEATURE_FLAG_CONFLICT",
          detail: "Không thể xử lý",
          errors: [{ field: "/reason", code: "INVALID_VALUE", message: "Giá trị không hợp lệ." }],
        }),
        { status, headers: { "Content-Type": "application/problem+json" } },
      ),
    ),
  );
  await expect(featureFlagsApi("token").list()).rejects.toMatchObject({
    status,
    code: "FEATURE_FLAG_CONFLICT",
    fieldErrors: [{ field: "/reason" }],
  });
});

it("reports network errors through ApiError", async () => {
  vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("offline")));
  await expect(featureFlagsApi("token").list()).rejects.toBeInstanceOf(ApiError);
});
