import { afterEach, expect, it, vi } from "vitest";
import { subscriptionsApi } from "./api";

afterEach(() => vi.unstubAllGlobals());
it("reads a reconciliation and posts the expected revision and reason", async () => {
  const fetchMock = vi.fn().mockImplementation(
    async () =>
      new Response(JSON.stringify({ success: true, data: {} }), {
        headers: { "Content-Type": "application/json" },
      }),
  );
  vi.stubGlobal("fetch", fetchMock);
  const api = subscriptionsApi("token");
  const body = { expectedRevision: 0, reason: "Đối soát" };
  await api.reconcileActiveStudents("w/a", "2026-11");
  await api.reviseActiveStudents("w/a", "2026-11", body);
  const [[getUrl, getInit], [postUrl, postInit]] = fetchMock.mock.calls as [string, RequestInit][];
  const base = "/api/v1/subscription/workspaces/w%2Fa/active-students/2026-11";
  expect(new URL(getUrl).pathname).toBe(`${base}/reconciliation`);
  expect(getInit.method ?? "GET").toBe("GET");
  expect(getInit.body).toBeUndefined();
  expect(new URL(postUrl).pathname).toBe(`${base}/revisions`);
  expect(postInit.method).toBe("POST");
  expect(JSON.parse(String(postInit.body))).toEqual(body);
});
it("reads active student months and pages with encoded parameters", async () => {
  const fetchMock = vi.fn().mockImplementation(
    async () =>
      new Response(JSON.stringify({ success: true, data: { items: [] } }), {
        headers: { "Content-Type": "application/json" },
      }),
  );
  vi.stubGlobal("fetch", fetchMock);
  const api = subscriptionsApi("token");
  await api.activeStudentMonths("w/a", "2026-07", "2026-12");
  await api.activeStudents("w/a", "2026-12", 2);
  expect(
    fetchMock.mock.calls.map(([url]) => {
      const target = new URL(String(url));
      return [target.pathname, Object.fromEntries(target.searchParams)];
    }),
  ).toEqual([
    ["/api/v1/subscription/workspaces/w%2Fa/active-students", { from: "2026-07", to: "2026-12" }],
    ["/api/v1/subscription/workspaces/w%2Fa/active-students/2026-12/students", { page: "2" }],
  ]);
});
it("posts encoded start/transition bodies with bearer authentication", async () => {
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: { id: "s" } }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const api = subscriptionsApi("token");
  const start = { action: "TRIAL", planCode: "TEST", reason: "Dùng thử" } as const;
  const transition = {
    type: "RENEW",
    expectedRevision: 2,
    reason: "Gia hạn",
    termEndsAt: "2027-02-01T03:00:00.000Z",
  } as const;
  await api.start("w/a", start);
  await api.transition("s/a", transition);
  const payment = { paymentReference: "REF", amountVnd: 0, note: "Ghi chú" };
  const voided = { reason: "Hủy" };
  await api.recordPayment("s/a", "i/a", payment);
  await api.voidInvoice("s/a", "i/a", voided);
  const calls = fetchMock.mock.calls as [string, RequestInit][];
  expect(calls.map(([url]) => new URL(url).pathname)).toEqual([
    "/api/v1/subscription/workspaces/w%2Fa/subscriptions",
    "/api/v1/subscription/subscriptions/s%2Fa/transitions",
    "/api/v1/subscription/subscriptions/s%2Fa/invoices/i%2Fa/payment",
    "/api/v1/subscription/subscriptions/s%2Fa/invoices/i%2Fa/void",
  ]);
  calls.forEach(([, init], index) => {
    expect(init.method).toBe("POST");
    expect(init.headers).toMatchObject({
      Authorization: "Bearer token",
      "Content-Type": "application/json",
    });
    expect(JSON.parse(String(init.body))).toEqual([start, transition, payment, voided][index]);
  });
});
it("unwraps read responses, encodes IDs and sends the token", async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(JSON.stringify({ success: true, data: { open: null } }), {
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetchMock);
  expect(await subscriptionsApi("test-token").workspaceSubscriptions("w/a")).toEqual({
    open: null,
  });
  fetchMock.mockResolvedValue(
    new Response(JSON.stringify({ success: true, data: { id: "s" } }), {
      headers: { "Content-Type": "application/json" },
    }),
  );
  expect(await subscriptionsApi("test-token").subscription("s/a")).toEqual({ id: "s" });
  expect(fetchMock.mock.calls.map(([url, init]) => [new URL(String(url)).pathname, init])).toEqual([
    [
      "/api/v1/subscription/workspaces/w%2Fa/subscriptions",
      { headers: { Authorization: "Bearer test-token" } },
    ],
    [
      "/api/v1/subscription/subscriptions/s%2Fa",
      { headers: { Authorization: "Bearer test-token" } },
    ],
  ]);
});
it.each([401, 403, 422])("preserves API problem %s", async (status) => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValue(
        new Response(
          JSON.stringify({ code: "SUBSCRIPTION_NOT_APPLICABLE", detail: "Không áp dụng" }),
          { status, headers: { "Content-Type": "application/problem+json" } },
        ),
      ),
  );
  await expect(subscriptionsApi("token").workspaceSubscriptions("w")).rejects.toMatchObject({
    status,
    code: "SUBSCRIPTION_NOT_APPLICABLE",
    message: "Không áp dụng",
  });
});
