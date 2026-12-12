// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import type { LoginSession } from "@teachmate/auth";
import { ChildrenList } from "./LinkedChildren";
import * as api from "./api";
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  listLinkedChildren: vi.fn(),
  revokeGuardianLink: vi.fn(),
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
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});
afterEach(cleanup);
function mount() {
  return render(
    <MemoryRouter>
      <ChildrenList session={session} />
    </MemoryRouter>,
  );
}
it("shows loading then empty, without sample progress or names", async () => {
  vi.mocked(api.listLinkedChildren).mockResolvedValue([]);
  mount();
  expect(screen.getByText("Đang tải…")).toBeTruthy();
  await screen.findByText("Chưa có học sinh nào được liên kết");
  expect(screen.queryByText(/86%/)).toBeNull();
});
it("shows server errors", async () => {
  vi.mocked(api.listLinkedChildren).mockRejectedValue(new Error("Không thể tải con."));
  mount();
  expect((await screen.findByRole("alert")).textContent).toContain("Không thể tải con.");
  expect(screen.getByRole("link", { name: "Liên kết con" }).getAttribute("href")).toBe(
    "/guardian-links/accept",
  );
});
it("denies a session without a parent membership", () => {
  render(<ChildrenList session={{ ...session, user: { ...session.user, memberships: [] } }} />);
  expect(screen.getByText(/không có quyền phụ huynh/)).toBeTruthy();
  expect(api.listLinkedChildren).not.toHaveBeenCalled();
});
it("shows only server-linked children, confirms a reason and disables revocation while pending", async () => {
  vi.mocked(api.listLinkedChildren).mockResolvedValue([
    {
      linkId: "link",
      studentId: "child",
      studentDisplayName: "Con đã liên kết",
      linkedAt: "2026-10-28T00:00:00Z",
    },
  ]);
  let resolve!: (v: unknown) => void;
  vi.mocked(api.revokeGuardianLink).mockImplementation(
    () =>
      new Promise((r) => {
        resolve = r;
      }),
  );
  mount();
  await screen.findByText("Con đã liên kết");
  expect(screen.getByRole("link", { name: "Quản lý đồng ý" }).getAttribute("href")).toBe(
    "/children/child/consent",
  );
  expect(screen.queryByText("Con chưa liên kết")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Hủy liên kết" }));
  fireEvent.change(screen.getByLabelText("Lý do (không bắt buộc)"), {
    target: { value: "Lý do mẫu" },
  });
  fireEvent.click(screen.getAllByRole("button", { name: "Hủy liên kết" }).at(-1)!);
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "Đang xử lý…" }).hasAttribute("disabled")).toBe(true),
  );
  expect(api.revokeGuardianLink).toHaveBeenCalledWith(
    expect.any(String),
    session,
    "parent-workspace",
    "link",
    "Lý do mẫu",
  );
  vi.mocked(api.listLinkedChildren).mockResolvedValue([]);
  resolve({});
  await screen.findByText("Chưa có học sinh nào được liên kết");
});
