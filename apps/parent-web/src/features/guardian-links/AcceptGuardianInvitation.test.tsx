// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { AcceptGuardianInvitation } from "./AcceptGuardianInvitation";
import * as api from "./api";
const mocks = vi.hoisted(() => ({ session: null as LoginSession | null }));
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: () => ({ session: mocks.session }) }));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  acceptGuardianInvitation: vi.fn(),
}));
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
beforeEach(() => {
  vi.clearAllMocks();
  mocks.session = session;
  window.history.replaceState(null, "", "/guardian-links/accept");
});
afterEach(cleanup);
function mount() {
  return render(
    <MemoryRouter>
      <AcceptGuardianInvitation />
    </MemoryRouter>,
  );
}
it("prefills and strips a token without fetching until confirmation, and clears it on success", async () => {
  window.history.replaceState(null, "", "/guardian-links/accept?token=email-only-token");
  vi.mocked(api.acceptGuardianInvitation).mockResolvedValue({
    linkId: "link",
    studentId: "child",
    studentDisplayName: "Con",
    linkedAt: "2026-10-28T00:00:00Z",
  });
  mount();
  expect((screen.getByLabelText("Mã liên kết") as HTMLInputElement).value).toBe("email-only-token");
  expect(window.location.search).toBe("");
  expect(api.acceptGuardianInvitation).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: "Xác nhận liên kết" }));
  await screen.findByText("Đã liên kết với Con.");
});
it("accepts a manual code and disables the button while pending", async () => {
  let resolve!: (v: api.LinkedChild) => void;
  vi.mocked(api.acceptGuardianInvitation).mockImplementation(
    () =>
      new Promise((r) => {
        resolve = r;
      }),
  );
  mount();
  fireEvent.change(screen.getByLabelText("Mã liên kết"), { target: { value: "ABCD-EFGH" } });
  fireEvent.click(screen.getByRole("button", { name: "Xác nhận liên kết" }));
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "Đang xác nhận…" }).hasAttribute("disabled")).toBe(
      true,
    ),
  );
  resolve({
    linkId: "link",
    studentId: "child",
    studentDisplayName: null,
    linkedAt: "2026-10-28T00:00:00Z",
  });
  await screen.findByText(/Đã liên kết với học sinh/);
});
it.each([
  [410, "Liên kết đã hết hạn."],
  [409, "Lời mời không còn khả dụng."],
  [403, "Email phụ huynh không khớp."],
  [404, "Không tìm thấy lời mời."],
])("shows the safe Vietnamese problem for %s", async (status, message) => {
  vi.mocked(api.acceptGuardianInvitation).mockRejectedValue(
    new ApiError(Number(status), { detail: String(message) }),
  );
  mount();
  fireEvent.change(screen.getByLabelText("Mã liên kết"), { target: { value: "ABCD-EFGH" } });
  fireEvent.click(screen.getByRole("button", { name: "Xác nhận liên kết" }));
  expect((await screen.findByRole("alert")).textContent).toContain(message);
  expect(screen.getByLabelText("Mã liên kết").getAttribute("aria-invalid")).toBe("true");
});
it("strips secrets before login and does not put them in browser storage", () => {
  mocks.session = null;
  window.history.replaceState(null, "", "/guardian-links/accept?token=email-only-token");
  const store = vi.spyOn(Storage.prototype, "setItem");
  mount();
  expect(screen.getByText(/mở lại email/)).toBeTruthy();
  expect(window.location.search).toBe("");
  expect(store).not.toHaveBeenCalled();
  store.mockRestore();
});
