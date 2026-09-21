import { afterEach, describe, expect, it, vi } from "vitest";
import { isSessionValid, requestSession } from "./index";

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
            roles: ["TEACHER" as const],
          },
        ],
      },
    };
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, json: () => Promise.resolve(session) });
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

  it("uses a generic message for rejected credentials", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 401 }));

    await expect(
      requestSession("https://api.example.test", "login", {
        email: "unknown@example.test",
        password: "wrong-password",
        workspace: "STUDENT",
      }),
    ).rejects.toThrow("Email hoặc mật khẩu không đúng.");
  });
});
