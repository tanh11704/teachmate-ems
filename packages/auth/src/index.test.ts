import { afterEach, describe, expect, it, vi } from "vitest";
import {
  hasPermission,
  hasPortalAccess,
  isSessionValid,
  refreshSession,
  requestLogout,
  requestSession,
  type LoginSession,
} from "./index";

afterEach(() => vi.unstubAllGlobals());

describe("isSessionValid", () => {
  it("accepts only a session whose expiry is in the future", () => {
    vi.useFakeTimers();
    try {
      vi.setSystemTime(new Date("2026-01-01T00:00:00Z"));
      const now = Date.now();
      expect(isSessionValid({ accessToken: "test", expiresAt: now + 1 })).toBe(true);
      expect(isSessionValid({ accessToken: "test", expiresAt: now })).toBe(false);
      expect(isSessionValid(undefined)).toBe(false);
    } finally {
      vi.useRealTimers();
    }
  });
});

describe("requestSession", () => {
  it("authenticates independently from the current portal", async () => {
    const session = {
      accessToken: "token",
      expiresAt: "2026-01-01T00:15:00Z",
      user: {
        id: "user",
        email: "teacher@example.test",
        memberships: [
          {
            workspaceId: "workspace",
            workspaceName: "Không gian cá nhân",
            workspaceType: "PERSONAL" as const,
            roles: ["TEACHER" as const],
            permissions: ["CLASSROOM_READ" as const],
          },
        ],
      },
    };
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: () =>
        Promise.resolve({
          success: true,
          code: "REQUEST_SUCCEEDED",
          message: "Đăng nhập thành công.",
          data: session,
          meta: { timestamp: "2026-09-23T00:00:00Z" },
        }),
    });
    vi.stubGlobal("fetch", fetchMock);

    await expect(
      requestSession("https://api.example.test", "login", {
        email: "teacher@example.test",
        password: "long-test-password",
        workspace: "TEACHER",
      }),
    ).resolves.toEqual(session);
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.example.test/api/v1/auth/login",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({
          email: "teacher@example.test",
          password: "long-test-password",
        }),
      }),
    );
  });

  it("preserves a platform admin membership from the login response", async () => {
    const session: LoginSession = {
      accessToken: "test-token",
      expiresAt: "2099-01-01T00:00:00Z",
      user: {
        id: "admin",
        email: "admin@example.test",
        avatarUrl: "",
        memberships: [
          {
            workspaceId: "platform",
            workspaceName: "Nền tảng TeachMate",
            workspaceType: "PLATFORM",
            roles: ["SYSTEM_ADMIN"],
            permissions: ["CONTENT_READ"],
          },
        ],
      },
    };
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ success: true, data: session }), {
          status: 200,
          headers: { "content-type": "application/json" },
        }),
      ),
    );
    const result = await requestSession("https://api.example.test", "login", {
      email: "admin@example.test",
      password: "test-password",
      workspace: "ADMIN",
    });
    expect(result).toEqual(session);
    expect(hasPortalAccess(result, "ADMIN")).toBe(true);
    expect(hasPermission(result, "CONTENT_READ", "platform")).toBe(true);
  });

  it("uses a generic message for rejected credentials", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 401,
        headers: new Headers({ "content-type": "application/problem+json" }),
        json: () =>
          Promise.resolve({
            code: "INVALID_CREDENTIALS",
            detail: "Email hoặc mật khẩu không đúng.",
          }),
      }),
    );

    await expect(
      requestSession("https://api.example.test", "login", {
        email: "unknown@example.test",
        password: "wrong-password",
        workspace: "STUDENT",
      }),
    ).rejects.toThrow("Email hoặc mật khẩu không đúng.");
  });
});

describe("refresh-token client", () => {
  it("uses credentialed requests without exposing a refresh token", async () => {
    const session = {
      accessToken: "rotated-token",
      expiresAt: "2099-01-01T00:15:00Z",
      user: { id: "user", email: "user@example.test", memberships: [] },
    };
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: () =>
        Promise.resolve({
          success: true,
          code: "REQUEST_SUCCEEDED",
          message: "Làm mới phiên thành công.",
          data: session,
          meta: { timestamp: "2026-09-23T00:00:00Z" },
        }),
    });
    vi.stubGlobal("fetch", fetchMock);

    await expect(refreshSession("https://api.example.test")).resolves.toEqual(session);
    expect(fetchMock).toHaveBeenCalledWith("https://api.example.test/api/v1/auth/refresh", {
      method: "POST",
      credentials: "include",
    });
  });

  it("does not return a cached session after logout", async () => {
    const baseUrl = "https://logout-cache.example.test";
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        headers: new Headers({ "content-type": "application/json" }),
        json: async () => ({ data: { accessToken: "test-access-token" } }),
      })
      .mockResolvedValueOnce({ ok: true, status: 204, headers: new Headers() })
      .mockResolvedValueOnce({
        ok: false,
        status: 401,
        headers: new Headers({ "content-type": "application/problem+json" }),
        json: async () => ({ code: "INVALID_REFRESH_TOKEN", detail: "Phiên đã kết thúc." }),
      });
    vi.stubGlobal("fetch", fetchMock);
    const first = refreshSession(baseUrl);
    expect(refreshSession(baseUrl)).toBe(first);
    await first;
    await requestLogout(baseUrl);
    await expect(refreshSession(baseUrl)).rejects.toThrow("Phiên đã kết thúc.");
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("retries once another tab has rotated the shared refresh cookie", async () => {
    const baseUrl = "https://refresh-conflict.example.test";
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({
        ok: false,
        status: 409,
        headers: new Headers({ "content-type": "application/problem+json" }),
        json: async () => ({ code: "REFRESH_TOKEN_CONCURRENTLY_USED" }),
      })
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        headers: new Headers({ "content-type": "application/json" }),
        json: async () => ({
          success: true,
          code: "OK",
          message: "ok",
          data: { accessToken: "test-access-token" },
        }),
      });
    vi.stubGlobal("fetch", fetchMock);
    await expect(refreshSession(baseUrl)).resolves.toMatchObject({
      accessToken: "test-access-token",
    });
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("does not retry a rejected refresh token", async () => {
    const baseUrl = "https://refresh-rejected.example.test";
    const fetchMock = vi.fn().mockResolvedValue({
      ok: false,
      status: 401,
      headers: new Headers({ "content-type": "application/problem+json" }),
      json: async () => ({ code: "INVALID_REFRESH_TOKEN", detail: "Phiên đã kết thúc." }),
    });
    vi.stubGlobal("fetch", fetchMock);
    await expect(refreshSession(baseUrl)).rejects.toThrow("Phiên đã kết thúc.");
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("clears the server-side session through a credentialed logout", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 204,
      headers: new Headers(),
    });
    vi.stubGlobal("fetch", fetchMock);

    await requestLogout("https://api.example.test");
    expect(fetchMock).toHaveBeenCalledWith("https://api.example.test/api/v1/auth/logout", {
      method: "POST",
      credentials: "include",
    });
  });
});

describe("RBAC helpers", () => {
  const session = {
    accessToken: "token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "account",
      email: "owner@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "school-a",
          workspaceName: "Trường A",
          workspaceType: "ORGANIZATION" as const,
          roles: ["ORG_OWNER" as const],
          permissions: ["CLASSROOM_READ" as const, "MEMBERSHIP_MANAGE" as const],
        },
      ],
    },
  };

  it("allows an organization owner into the educator portal", () => {
    expect(hasPortalAccess(session, "TEACHER")).toBe(true);
  });

  it("scopes permission checks to a workspace when requested", () => {
    expect(hasPermission(session, "MEMBERSHIP_MANAGE", "school-a")).toBe(true);
    expect(hasPermission(session, "MEMBERSHIP_MANAGE", "school-b")).toBe(false);
    expect(hasPermission(session, "ASSESSMENT_TAKE")).toBe(false);
  });
});

describe("email verification client", () => {
  it("registers an intent without accepting a session and rejects ADMIN", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 202,
      headers: new Headers({ "content-type": "application/json" }),
      json: async () => ({ success: true, data: { nextStep: "VERIFY_EMAIL" } }),
    });
    vi.stubGlobal("fetch", fetchMock);
    const { requestRegistration } = await import("./index");
    await expect(
      requestRegistration("https://api.example.test", {
        email: "teacher@example.test",
        password: "test-password-value",
        workspace: "TEACHER",
      }),
    ).resolves.toBeUndefined();
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.example.test/api/v1/auth/register",
      expect.objectContaining({
        method: "POST",
        credentials: "include",
        body: JSON.stringify({
          email: "teacher@example.test",
          password: "test-password-value",
          intent: "TEACHING",
        }),
      }),
    );
    await expect(
      requestRegistration("https://api.example.test", {
        email: "admin@example.test",
        password: "test-password-value",
        workspace: "ADMIN",
      }),
    ).rejects.toThrow("Không thể tự đăng ký");
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
  it("confirms using a link plus password and returns the session", async () => {
    const session = {
      accessToken: "test-access",
      expiresAt: "2099-01-01T00:00:00Z",
      user: { id: "test-user", email: "teacher@example.test", memberships: [] },
    };
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: async () => ({ success: true, data: session }),
    });
    vi.stubGlobal("fetch", fetchMock);
    const { confirmEmailVerification } = await import("./index");
    await expect(
      confirmEmailVerification(
        "https://api.example.test",
        "test-verification",
        "test-password-value",
      ),
    ).resolves.toEqual(session);
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.example.test/api/v1/auth/email-verifications/confirm",
      expect.objectContaining({
        method: "POST",
        credentials: "include",
        body: JSON.stringify({ token: "test-verification", password: "test-password-value" }),
      }),
    );
  });
  it("resends without accepting a session", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 202,
      headers: new Headers({ "content-type": "application/json" }),
      json: async () => ({ success: true, data: { nextStep: "VERIFY_EMAIL" } }),
    });
    vi.stubGlobal("fetch", fetchMock);
    const { resendEmailVerification } = await import("./index");
    await expect(
      resendEmailVerification("https://api.example.test", "teacher@example.test"),
    ).resolves.toBeUndefined();
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.example.test/api/v1/auth/email-verifications/resend",
      expect.objectContaining({
        method: "POST",
        credentials: "include",
        body: JSON.stringify({ email: "teacher@example.test" }),
      }),
    );
  });
});
