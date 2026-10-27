import type { LoginSession } from "@teachmate/auth";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  createInvitation,
  revokeInvitation,
  listMembers,
  listMemberHistory,
  changeMemberRole,
  changeMemberStatus,
} from "./api";

const session: LoginSession = {
  accessToken: "member-test-token",
  expiresAt: "2026-09-25T23:00:00Z",
  user: { id: "account-1", email: "owner@example.test", avatarUrl: "", memberships: [] },
};

afterEach(() => vi.unstubAllGlobals());

describe("organization invitation API", () => {
  it("creates an email-bound invitation in the active tenant", async () => {
    const fetchMock = successFetch({ invitation: { id: "invite-1" }, code: "ABCD-EFGH" });
    vi.stubGlobal("fetch", fetchMock);
    vi.stubGlobal("crypto", { randomUUID: () => "request-key" });

    await createInvitation(
      "http://localhost:8080",
      session,
      "workspace-1",
      "teacher@example.test",
      "TEACHER",
    );

    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/organizations/current/invitations",
      {
        method: "POST",
        headers: {
          Authorization: "Bearer member-test-token",
          "Content-Type": "application/json",
          "Idempotency-Key": "request-key",
          "X-Tenant-Id": "workspace-1",
        },
        body: JSON.stringify({ email: "teacher@example.test", role: "TEACHER" }),
      },
    );
  });

  it("revokes an invitation in the active tenant", async () => {
    const fetchMock = successFetch({ id: "invite-1", status: "REVOKED" });
    vi.stubGlobal("fetch", fetchMock);

    await revokeInvitation("http://localhost:8080", session, "workspace-1", "invite-1");

    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/organizations/current/invitations/invite-1",
      {
        method: "DELETE",
        headers: {
          Authorization: "Bearer member-test-token",
          "X-Tenant-Id": "workspace-1",
        },
      },
    );
  });
});

function successFetch(data: unknown) {
  return vi.fn().mockResolvedValue({
    ok: true,
    status: 200,
    headers: new Headers({ "content-type": "application/json" }),
    json: () =>
      Promise.resolve({
        success: true,
        code: "REQUEST_SUCCEEDED",
        message: "Thành công.",
        data,
        meta: { timestamp: "2026-09-25T22:00:00Z" },
      }),
  });
}

describe("organization membership API", () => {
  it.each([
    ["role", { role: "REVIEWER", reason: "Phân công mới" }],
    ["status", { status: "SUSPENDED", reason: "Tạm nghỉ" }],
  ])("updates %s with a reason and tenant headers", async (kind, body) => {
    const fetchMock = successFetch({ membershipId: "member-1" });
    vi.stubGlobal("fetch", fetchMock);
    if (kind === "role")
      await changeMemberRole(
        "http://localhost:8080",
        session,
        "workspace-1",
        "member-1",
        "REVIEWER",
        "Phân công mới",
      );
    else
      await changeMemberStatus(
        "http://localhost:8080",
        session,
        "workspace-1",
        "member-1",
        "SUSPENDED",
        "Tạm nghỉ",
      );
    expect(fetchMock).toHaveBeenCalledWith(
      `http://localhost:8080/api/v1/organizations/current/members/member-1/${kind}`,
      {
        method: "PUT",
        headers: {
          Authorization: "Bearer member-test-token",
          "X-Tenant-Id": "workspace-1",
          "Content-Type": "application/json",
        },
        body: JSON.stringify(body),
      },
    );
  });
  it.each([false, true])("lists members or history in the selected tenant: %s", async (history) => {
    const fetchMock = successFetch([]);
    vi.stubGlobal("fetch", fetchMock);
    if (history)
      await listMemberHistory("http://localhost:8080", session, "workspace-1", "member-1");
    else await listMembers("http://localhost:8080", session, "workspace-1");
    expect(fetchMock).toHaveBeenCalledWith(
      `http://localhost:8080/api/v1/organizations/current/members${history ? "/member-1/history" : ""}`,
      { headers: { Authorization: "Bearer member-test-token", "X-Tenant-Id": "workspace-1" } },
    );
  });
});
