import { afterEach, describe, expect, it, vi } from "vitest";
import { platformAdminApi } from "./api";

afterEach(() => vi.unstubAllGlobals());

function stubFetch(data: unknown) {
  const fetchMock = vi.fn().mockResolvedValue({
    ok: true,
    status: 200,
    headers: new Headers({ "content-type": "application/json" }),
    json: () => Promise.resolve({ success: true, data }),
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}
const call = (mock: ReturnType<typeof vi.fn>, index = 0) => {
  const [url, init] = mock.mock.calls[index] as [string, RequestInit];
  return { url: new URL(url), init };
};

describe("platform admin API", () => {
  it("searches accounts with query parameters and the bearer token", async () => {
    const fetchMock = stubFetch([]);
    expect(
      await platformAdminApi("admin-token").searchAccounts({
        q: "an@example.test",
        status: "SUSPENDED",
        limit: 20,
      }),
    ).toEqual([]);
    const { url, init } = call(fetchMock);
    expect(url.pathname).toBe("/api/v1/admin/accounts");
    expect(Object.fromEntries(url.searchParams)).toEqual({
      q: "an@example.test",
      status: "SUSPENDED",
      limit: "20",
    });
    expect(init.method).toBe("GET");
    expect(init.headers).toMatchObject({ Authorization: "Bearer admin-token" });
  });

  it("omits empty tenant filters and encodes path ids", async () => {
    const fetchMock = stubFetch([]);
    const api = platformAdminApi("t");
    await api.searchTenants({ q: "", type: "ORGANIZATION" });
    await api.tenantScope("a/b");
    expect(call(fetchMock).url.search).toBe("?type=ORGANIZATION");
    expect(call(fetchMock, 1).url.pathname).toBe("/api/v1/admin/tenants/a%2Fb/scope");
  });

  it("posts the reason to lock and unlock endpoints", async () => {
    const fetchMock = stubFetch({});
    const api = platformAdminApi("t");
    await api.changeLock("accounts", "acc-1", true, "Phát hiện đăng nhập bất thường");
    await api.changeLock("tenants", "ws-1", false, "Đã xác minh");
    const lock = call(fetchMock);
    expect(lock.url.pathname).toBe("/api/v1/admin/accounts/acc-1/lock");
    expect(lock.init.method).toBe("POST");
    expect(JSON.parse(lock.init.body as string)).toEqual({
      reason: "Phát hiện đăng nhập bất thường",
    });
    expect(call(fetchMock, 1).url.pathname).toBe("/api/v1/admin/tenants/ws-1/unlock");
  });

  it("lists actions for a target with cursor", async () => {
    const fetchMock = stubFetch({ items: [], nextCursor: null, hasMore: false });
    await platformAdminApi("t").actions({ workspaceId: "ws-1", limit: 10, cursor: "c|+" });
    const { url } = call(fetchMock);
    expect(url.pathname).toBe("/api/v1/admin/actions");
    expect(Object.fromEntries(url.searchParams)).toEqual({
      workspaceId: "ws-1",
      limit: "10",
      cursor: "c|+",
    });
  });
});
