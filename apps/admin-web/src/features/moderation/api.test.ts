import { afterEach, expect, it, vi } from "vitest";
import { moderationApi } from "./api";

afterEach(() => vi.unstubAllGlobals());

it("encodes page cursors, sends the reviewed version and resolves an appeal", async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(JSON.stringify({ success: true, data: {} }), {
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal(
    "fetch",
    vi.fn(async (...args: unknown[]) => (await fetchMock(...args)).clone()),
  );
  const api = moderationApi("admin-fixture");
  await api.listCases({ status: "OPEN", cursor: "c|+", limit: 10 });
  await api.caseDetail("case/1");
  await api.decide("case/1", "WARN", "Lý do mẫu", 8);
  await api.listAppeals({ status: "UPHELD" });
  await api.resolve("appeal/1", "OVERTURN", "Đã xác minh");
  const paths = fetchMock.mock.calls.map(([url]) => new URL(url));
  expect(paths.map((url) => url.pathname)).toEqual([
    "/api/v1/admin/moderation/cases",
    "/api/v1/admin/moderation/cases/case%2F1",
    "/api/v1/admin/moderation/cases/case%2F1/decisions",
    "/api/v1/admin/moderation/appeals",
    "/api/v1/admin/moderation/appeals/appeal%2F1/resolution",
  ]);
  expect(Object.fromEntries(paths[0].searchParams)).toEqual({
    status: "OPEN",
    cursor: "c|+",
    limit: "10",
  });
  expect(paths[3].searchParams.get("status")).toBe("UPHELD");
  expect(fetchMock.mock.calls[2][1]).toMatchObject({
    method: "POST",
    headers: { Authorization: "Bearer admin-fixture" },
  });
  expect(JSON.parse(fetchMock.mock.calls[2][1].body)).toEqual({
    action: "WARN",
    reason: "Lý do mẫu",
    expectedVersion: 8,
  });
  expect(JSON.parse(fetchMock.mock.calls[4][1].body)).toEqual({
    outcome: "OVERTURN",
    reason: "Đã xác minh",
  });
});
