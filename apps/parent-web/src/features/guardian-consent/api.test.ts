import { afterEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import {
  disputeGuardianConsent,
  getChildConsent,
  grantGuardianConsent,
  parentConsentTenant,
  withdrawGuardianConsent,
} from "./api";

const session: LoginSession = {
  accessToken: "test-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "parent-1",
    email: "parent@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "progress-only",
        workspaceName: "Read only",
        workspaceType: "PERSONAL",
        roles: ["PARENT"],
        permissions: ["CHILD_PROGRESS_READ"],
      },
      {
        workspaceId: "parent-workspace",
        workspaceName: "Parent",
        workspaceType: "PERSONAL",
        roles: ["PARENT"],
        permissions: ["CHILD_PROGRESS_READ", "CHILD_CONSENT_MANAGE"],
      },
    ],
  },
};

afterEach(() => vi.unstubAllGlobals());

it("selects the parent membership with CHILD_CONSENT_MANAGE and sends auth, tenant and Idempotency-Key headers", async () => {
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: {} }), {
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);

  const tenant = parentConsentTenant(session);
  expect(tenant).toBe("parent-workspace");

  await getChildConsent("http://localhost:8080", session, tenant!, "student-1");
  await grantGuardianConsent(
    "http://localhost:8080",
    session,
    tenant!,
    "student-1",
    {
      policyId: "policy-1",
      purposes: ["CORE_ASSESSMENT"],
      relationshipAssertion: true,
    },
    "fixed-idem-key",
  );
  await withdrawGuardianConsent(
    "http://localhost:8080",
    session,
    tenant!,
    "consent-1",
    "Lý do rút",
  );
  await disputeGuardianConsent(
    "http://localhost:8080",
    session,
    tenant!,
    "consent-1",
    "Không phải tôi xác nhận",
  );

  expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
    "http://localhost:8080/api/v1/consent/children/student-1",
    "http://localhost:8080/api/v1/consent/children/student-1/grants",
    "http://localhost:8080/api/v1/consent/grants/consent-1/withdraw",
    "http://localhost:8080/api/v1/consent/grants/consent-1/disputes",
  ]);

  for (const call of fetchMock.mock.calls) {
    expect(call[1].headers).toMatchObject({
      Authorization: "Bearer test-token",
      "X-Tenant-Id": "parent-workspace",
    });
  }

  expect(fetchMock.mock.calls[1][1].headers["Idempotency-Key"]).toBe("fixed-idem-key");
  expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({
    policyId: "policy-1",
    purposes: ["CORE_ASSESSMENT"],
    relationshipAssertion: true,
  });
  expect(fetchMock.mock.calls[2][1].headers["Idempotency-Key"]).toBeTruthy();
  expect(JSON.parse(fetchMock.mock.calls[2][1].body)).toEqual({ reason: "Lý do rút" });
  expect(JSON.parse(fetchMock.mock.calls[3][1].body)).toEqual({
    reason: "Không phải tôi xác nhận",
  });
});
