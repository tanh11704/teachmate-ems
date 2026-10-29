import { afterEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { createGuardianInvitation, revokeGuardianInvitation } from "./api";
afterEach(() => vi.unstubAllGlobals());
it("sends the student's own tenant and only the email; revoked invitations use the scoped route", async () => {
  const session: LoginSession = {
    accessToken: "test",
    expiresAt: "2099-01-01T00:00:00Z",
    user: { id: "student", email: "student@example.test", avatarUrl: "", memberships: [] },
  };
  const request = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: { emailDelivered: true } }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", request);
  await createGuardianInvitation(
    "http://localhost:8080",
    session,
    "student-tenant",
    "parent@example.test",
  );
  expect(request.mock.calls[0][1].headers).toMatchObject({
    "X-Tenant-Id": "student-tenant",
    Authorization: "Bearer test",
  });
  expect(JSON.parse(request.mock.calls[0][1].body)).toEqual({ parentEmail: "parent@example.test" });
  await revokeGuardianInvitation("http://localhost:8080", session, "student-tenant", "invite");
  expect(request.mock.calls[1][0]).toContain("/guardian-links/student/invitations/invite");
  expect(request.mock.calls[1][1].method).toBe("DELETE");
});
