// @vitest-environment jsdom
import { afterEach, expect, it } from "vitest";
import {
  clearNotificationPath,
  notificationReturnPath,
  rememberNotificationPath,
} from "./returnPath";
afterEach(clearNotificationPath);
it("keeps only the internal owned-detail path across central sign-in", () => {
  const path = "/notifications/11111111-1111-4111-8111-111111111111";
  rememberNotificationPath(path);
  expect(notificationReturnPath()).toBe(path);
  clearNotificationPath();
  expect(notificationReturnPath()).toBeNull();
});
it("rejects external and unrelated destinations", () => {
  for (const path of [
    "https://example.invalid",
    "//example.invalid",
    "/classrooms",
    "/notifications/../auth/callback",
    "/notifications/11111111-1111-4111-8111-111111111111?token=secret",
  ]) {
    rememberNotificationPath(path);
    expect(notificationReturnPath()).toBeNull();
  }
});
