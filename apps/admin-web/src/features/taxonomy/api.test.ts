import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { draftApi, platformWorkspaceId } from "./api";

afterEach(() => vi.unstubAllGlobals());

function stubFetch() {
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: {} }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("crypto", { randomUUID: () => "idempotency-key" });
  return fetchMock;
}

it("finds the platform workspace among the admin memberships", () => {
  const membership = { workspaceName: "", roles: [], permissions: [] };
  const session = (types: ("PERSONAL" | "PLATFORM")[]): LoginSession => ({
    accessToken: "token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "admin",
      email: "admin@example.test",
      avatarUrl: "",
      memberships: types.map((workspaceType, index) => ({
        ...membership,
        workspaceId: `workspace-${index}`,
        workspaceType,
      })),
    },
  });
  expect(platformWorkspaceId(session(["PERSONAL", "PLATFORM"]))).toBe("workspace-1");
  expect(platformWorkspaceId(session(["PERSONAL"]))).toBeNull();
});

it("reads and edits the draft in the platform workspace", async () => {
  const fetchMock = stubFetch();
  const api = draftApi("token", "platform");
  const signal = new AbortController().signal;
  const tenant = { Authorization: "Bearer token", "X-Tenant-Id": "platform" };
  const json = { ...tenant, "Content-Type": "application/json" };

  await api.listSubjects(signal);
  await api.addTopic("subject-1", "chapter-1", "Tích phân");
  await api.renameConcept("concept-1", "Nguyên hàm");

  const url = "http://localhost:8080/api/v1/curriculum";
  expect(fetchMock.mock.calls).toEqual([
    [`${url}/subjects?status=ACTIVE`, { headers: tenant, signal }],
    [
      `${url}/subjects/subject-1/topics`,
      {
        method: "POST",
        headers: { ...json, "Idempotency-Key": "idempotency-key" },
        body: JSON.stringify({ parentId: "chapter-1", name: "Tích phân" }),
      },
    ],
    [
      `${url}/concepts/concept-1`,
      { method: "PATCH", headers: json, body: JSON.stringify({ name: "Nguyên hàm" }) },
    ],
  ]);
});
