import { afterEach, expect, it, vi } from "vitest";
import { personalModerationApi } from "./moderation";

afterEach(() => vi.unstubAllGlobals());

it("submits an account report and uses account-owned routes for decisions, appeals and notices", async () => {
  const fetchMock = vi.fn(
    async () =>
      new Response(JSON.stringify({ success: true, data: {} }), {
        headers: { "Content-Type": "application/json" },
      }),
  );
  vi.stubGlobal("fetch", fetchMock);
  const api = personalModerationApi("http://localhost:8080", "fixture-token");
  await api.report("account-id", "SPAM", "");
  await api.decisions();
  await api.appeal("decision/1", "Nội dung mẫu");
  await api.notices(2);
  await api.readNotice("notice/1");
  const calls = fetchMock.mock.calls as unknown as [string, RequestInit][];
  expect(calls.map(([url]) => new URL(url).pathname)).toEqual([
    "/api/v1/abuse-reports",
    "/api/v1/moderation/me/decisions",
    "/api/v1/moderation/me/decisions/decision%2F1/appeals",
    "/api/v1/moderation/me/notices",
    "/api/v1/moderation/me/notices/notice%2F1/read",
  ]);
  expect(calls[0][1].headers).toMatchObject({ Authorization: "Bearer fixture-token" });
  expect(calls[0][1].headers).not.toHaveProperty("X-Tenant-Id");
  expect(JSON.parse(calls[0][1].body as string)).toEqual({
    targetType: "ACCOUNT",
    targetId: "account-id",
    category: "SPAM",
  });
  expect(JSON.parse(calls[2][1].body as string)).toEqual({ statement: "Nội dung mẫu" });
  expect(new URL(calls[3][0]).searchParams.get("page")).toBe("2");
  expect(calls[4][1].method).toBe("PUT");
});
