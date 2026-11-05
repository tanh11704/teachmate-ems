// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { StudentHome } from "./StudentHome";

const mocks = vi.hoisted(() => ({ list: vi.fn(), session: null as LoginSession | null }));
vi.mock("../classrooms/api", () => ({ myEnrollments: mocks.list }));
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: () => ({ session: mocks.session }) }));
let container: HTMLDivElement;
let root: Root;
beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.session = {
    accessToken: "test-token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "student",
      email: "student@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "account-context",
          workspaceName: "Hồ sơ học sinh",
          workspaceType: "ACCOUNT",
          roles: ["STUDENT"],
          permissions: ["CLASSROOM_JOIN"],
        },
      ],
    },
  };
  mocks.list.mockResolvedValue({ items: [], totalItems: 0 });
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function render() {
  await act(async () =>
    root.render(
      <MemoryRouter>
        <StudentHome />
      </MemoryRouter>,
    ),
  );
  expect(container.textContent).not.toContain("2 bài tập");
}
it("shows loading while enrollments are pending", async () => {
  mocks.list.mockReturnValue(new Promise(() => {}));
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toBe("Đang tải…");
});
it("offers real code entry for a new ACCOUNT student", async () => {
  await render();
  expect(container.querySelector("h1")?.textContent).toBe("Bắt đầu bằng mã lớp");
  expect(container.querySelector("input#join-code")).not.toBeNull();
  expect(mocks.list).toHaveBeenCalledWith(expect.any(String), mocks.session, "account-context", 0);
});
it("links students with enrollments to their class list", async () => {
  mocks.list.mockResolvedValue({ items: [], totalItems: 2 });
  await render();
  expect(container.querySelector('a[href="/classrooms"]')?.textContent).toBe("Xem lớp học");
  expect(container.textContent).not.toContain("Bắt đầu bằng mã lớp");
  expect(container.textContent).toContain("Tham gia lớp khác bằng mã lớp");
});
it("shows the API error and retries", async () => {
  mocks.list.mockRejectedValueOnce(new Error("Không thể tải lớp học."));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Không thể tải lớp học.",
  );
  await act(async () => container.querySelector("button")?.click());
  expect(mocks.list).toHaveBeenCalledTimes(2);
  expect(container.querySelector("h1")?.textContent).toBe("Bắt đầu bằng mã lớp");
});
it("denies accounts without a student membership without requesting data", async () => {
  mocks.session!.user.memberships = [];
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Tài khoản chưa có quyền học sinh.",
  );
  expect(mocks.list).not.toHaveBeenCalled();
});
it("denies a student membership without a tenant", async () => {
  mocks.session!.user.memberships[0].workspaceId = "";
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Tài khoản chưa có quyền học sinh.",
  );
  expect(mocks.list).not.toHaveBeenCalled();
});
