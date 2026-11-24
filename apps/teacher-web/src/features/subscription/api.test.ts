import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { afterEach, describe, expect, it, vi } from "vitest";
import { getEntitlement } from "./api";
import { needsNotice, quotaMessage, usagePercent } from "./presentation";

const session: LoginSession = {
  accessToken: "entitlement-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "owner", email: "owner@example.test", avatarUrl: "", memberships: [] },
};

afterEach(() => vi.unstubAllGlobals());

describe("subscription entitlement API", () => {
  it("reads the active workspace entitlement with tenant header", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: () =>
        Promise.resolve({
          success: true,
          code: "REQUEST_SUCCEEDED",
          message: "Thành công.",
          data: { planCode: "TEACHER_FREE", quotas: [], features: [] },
          meta: { timestamp: "2026-11-24T00:00:00Z" },
        }),
    });
    vi.stubGlobal("fetch", fetchMock);

    const result = await getEntitlement("http://localhost:8080", session, "workspace-1");

    expect(result.planCode).toBe("TEACHER_FREE");
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/subscription/entitlement",
      {
        headers: { Authorization: "Bearer entitlement-token", "X-Tenant-Id": "workspace-1" },
      },
    );
  });

  it("surfaces the server message for a forbidden request", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 403,
        headers: new Headers({ "content-type": "application/problem+json" }),
        json: () => Promise.resolve({ code: "ACCESS_DENIED", detail: "Không có quyền." }),
      }),
    );
    await expect(getEntitlement("http://api", session, "w")).rejects.toBeInstanceOf(ApiError);
  });
});

describe("quota presentation", () => {
  const base = {
    code: "CLASSROOMS" as const,
    name: "Lớp đang mở",
    unlimited: false,
    measuredAt: "2026-11-24T01:00:00Z",
  };

  it("only warns for measured NEAR_LIMIT or REACHED quotas", () => {
    expect(needsNotice({ ...base, limit: 50, used: 10, usageStatus: "OK" })).toBe(false);
    expect(needsNotice({ ...base, limit: null, used: null, usageStatus: "UNMEASURED" })).toBe(
      false,
    );
    expect(needsNotice({ ...base, limit: 50, used: 40, usageStatus: "NEAR_LIMIT" })).toBe(true);
    expect(needsNotice({ ...base, limit: 50, used: 50, usageStatus: "REACHED" })).toBe(true);
    expect(needsNotice({ ...base, unlimited: true, limit: null, used: 5, usageStatus: "OK" })).toBe(
      false,
    );
  });

  it("describes usage in Vietnamese and caps the bar at 100%", () => {
    const near = { ...base, limit: 50, used: 45, usageStatus: "NEAR_LIMIT" as const };
    expect(quotaMessage(near)).toContain("Bạn đã dùng 45/50 lớp đang mở");
    expect(usagePercent(near)).toBe(90);
    expect(usagePercent({ ...near, used: 70, usageStatus: "REACHED" })).toBe(100);
    expect(usagePercent({ ...near, limit: 0, used: 0, usageStatus: "REACHED" })).toBe(100);
  });
});
