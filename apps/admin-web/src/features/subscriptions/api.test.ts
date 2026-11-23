import { afterEach, expect, it, vi } from "vitest";
import { subscriptionsApi } from "./api";

afterEach(() => vi.unstubAllGlobals());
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
