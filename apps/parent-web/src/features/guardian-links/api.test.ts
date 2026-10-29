import { afterEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import {
  parentTenant,
  listLinkedChildren,
  acceptGuardianInvitation,
  revokeGuardianLink,
} from "./api";
const session: LoginSession = {
  accessToken: "test-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "parent",
    email: "parent@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "teacher-workspace",
        workspaceName: "Teacher",
        workspaceType: "PERSONAL",
        roles: ["TEACHER"],
        permissions: [],
      },
      {
        workspaceId: "parent-workspace",
        workspaceName: "Parent",
        workspaceType: "PERSONAL",
        roles: ["PARENT"],
        permissions: ["CHILD_PROGRESS_READ"],
      },
    ],
  },
};
afterEach(() => vi.unstubAllGlobals());
it("uses the parent membership, never fetches an invitation URL and sends secrets only in the acceptance body", async () => {
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: [] }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const tenant = parentTenant(session)!;
  expect(tenant).toBe("parent-workspace");
  const url = "https://email.example.test/guardian-links/accept?token={{EMAIL_TOKEN}}";
  expect(fetchMock).not.toHaveBeenCalled();
  await listLinkedChildren("http://localhost:8080", session, tenant);
  await acceptGuardianInvitation("http://localhost:8080", session, tenant, url);
  await revokeGuardianLink("http://localhost:8080", session, tenant, "link", "Lý do mẫu");
  expect(fetchMock.mock.calls.map((c) => c[0])).toEqual([
    "http://localhost:8080/api/v1/guardian-links/children",
    "http://localhost:8080/api/v1/guardian-links/accept",
    "http://localhost:8080/api/v1/guardian-links/link/revoke",
  ]);
  for (const call of fetchMock.mock.calls)
    expect(call[1].headers).toMatchObject({
      Authorization: "Bearer test-token",
      "X-Tenant-Id": "parent-workspace",
    });
  expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ secret: url });
  expect(fetchMock.mock.calls[1][1].headers["Idempotency-Key"]).toBeTruthy();
});
