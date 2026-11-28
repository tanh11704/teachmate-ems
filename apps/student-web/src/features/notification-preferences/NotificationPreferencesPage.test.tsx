// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { PreferencesContent as Student } from "./NotificationPreferencesPage";
import { PreferencesContent as Teacher } from "../../../../teacher-web/src/features/notification-preferences/NotificationPreferencesPage";
import { PreferencesContent as Parent } from "../../../../parent-web/src/features/notification-preferences/NotificationPreferencesPage";
const api = vi.hoisted(() => ({ get: vi.fn(), save: vi.fn() }));
vi.mock("@teachmate/api-client", async (original) => ({
  ...(await original<typeof import("@teachmate/api-client")>()),
  notificationPreferencesApi: () => api,
}));
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: () => null }));
const session: LoginSession = {
  accessToken: "test-only",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "test-user", email: "test@example.invalid", avatarUrl: "", memberships: [] },
};
const defaults = ["ASSIGNMENT", "RESULT", "RISK", "REPORT"].map((type) => ({
  type,
  inApp: true,
  email: false,
}));
let container: HTMLDivElement, root: Root;
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
  api.get.mockResolvedValue(defaults);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
function button(label: string) {
  return container.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)!;
}
describe.each([
  ["student", Student],
  ["teacher", Teacher],
  ["parent", Parent],
] as const)("%s preferences", (_portal, Content) => {
  it("shows loading then safe defaults for all types", async () => {
    let finish!: (value: typeof defaults) => void;
    api.get.mockReturnValue(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    await act(async () => root.render(<Content session={session} tenantId="tenant" />));
    expect(container.textContent).toContain("Đang tải tùy chọn");
    await act(async () => finish(defaults));
    expect(container.querySelectorAll('button[aria-pressed="true"]')).toHaveLength(4);
    expect(container.querySelectorAll('button[aria-pressed="false"]')).toHaveLength(4);
  });
  it("keeps current consent until save succeeds and disables concurrent clicks", async () => {
    await act(async () => root.render(<Content session={session} tenantId="tenant" />));
    let finish!: (value: (typeof defaults)[number]) => void;
    api.save.mockReturnValue(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    await act(async () => button("Bài được giao · Email").click());
    expect(button("Bài được giao · Email").disabled).toBe(true);
    expect(button("Bài được giao · Email").getAttribute("aria-pressed")).toBe("false");
    await act(async () => finish({ type: "ASSIGNMENT", inApp: true, email: true }));
    expect(button("Bài được giao · Email").getAttribute("aria-pressed")).toBe("true");
    expect(container.textContent).toContain("Đã lưu tùy chọn");
  });
  it("preserves choices on save failure", async () => {
    api.save.mockRejectedValue(new Error("test"));
    await act(async () => root.render(<Content session={session} tenantId="tenant" />));
    await act(async () => button("Bài được giao · Email").click());
    expect(button("Bài được giao · Email").getAttribute("aria-pressed")).toBe("false");
    expect(container.textContent).toContain("Không thể tải hoặc lưu");
  });
  it("handles permission denied and allows reload", async () => {
    api.get.mockRejectedValue(
      new ApiError(403, { code: "NOTIFICATION_ACCESS_DENIED", detail: "test" }),
    );
    await act(async () => root.render(<Content session={session} tenantId="tenant" />));
    expect(container.querySelector('[role="alert"]')?.textContent).toContain("Bạn không có quyền");
    api.get.mockResolvedValue(defaults);
    await act(async () => container.querySelector<HTMLButtonElement>("button")!.click());
    expect(container.querySelectorAll("button[aria-pressed]")).toHaveLength(8);
  });
  it("handles an empty response", async () => {
    api.get.mockResolvedValue([]);
    await act(async () => root.render(<Content session={session} tenantId="tenant" />));
    expect(container.textContent).toContain("Chưa tải được danh sách");
  });
});
