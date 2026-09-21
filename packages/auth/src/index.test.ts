import { describe, expect, it, vi } from "vitest";
import { isSessionValid } from "./index";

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
