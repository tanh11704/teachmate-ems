import { afterEach, describe, expect, it, vi } from "vitest";
import { listAuditEvents } from "./api";

afterEach(() => vi.unstubAllGlobals());
describe("audit API", () => {
  it("uses query parameters and the authorization header through the shared client", async () => {
    const page = { items: [], nextCursor: null, hasMore: false };
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: () => Promise.resolve({ success: true, data: page }),
    });
    vi.stubGlobal("fetch", fetchMock);
    expect(
      await listAuditEvents("audit-test-token", {
        accountId: "11111111-1111-4111-8111-111111111111",
        roleCode: "REVIEWER",
        cursor: "cursor|+",
        limit: 1,
      }),
    ).toEqual(page);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    const parsed = new URL(url);
    expect(parsed.pathname).toBe("/api/v1/rbac/audit-events");
    expect(Object.fromEntries(parsed.searchParams)).toEqual({
      accountId: "11111111-1111-4111-8111-111111111111",
      roleCode: "REVIEWER",
      cursor: "cursor|+",
      limit: "1",
    });
    expect(init.headers).toMatchObject({ Authorization: "Bearer audit-test-token" });
  });
});
