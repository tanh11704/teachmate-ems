// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ClassroomInvitations } from "./ClassroomInvitations";
const mocks = vi.hoisted(() => ({ list: vi.fn(), accept: vi.fn(), changed: vi.fn() }));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  myInvitations: mocks.list,
  acceptClassroomInvitation: mocks.accept,
}));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "student",
    email: "student@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "student-workspace",
        workspaceName: "Cá nhân",
        workspaceType: "PERSONAL",
        roles: ["STUDENT"],
        permissions: ["CLASSROOM_JOIN"],
      },
    ],
  },
};
const page = {
  items: [
    {
      id: "invitation",
      classroomId: "classroom",
      classroomName: "Toán 12A",
      subject: "Toán",
      createdAt: "2026-10-29T00:00:00Z",
      expiresAt: "2026-11-05T00:00:00Z",
    },
  ],
  page: 0,
  size: 20,
  totalItems: 1,
  totalPages: 1,
  hasNext: false,
};
let container: HTMLDivElement, root: Root;
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.list.mockResolvedValue(page);
  mocks.accept.mockResolvedValue({});
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function render(value = session) {
  await act(async () =>
    root.render(<ClassroomInvitations session={value} onAccepted={mocks.changed} />),
  );
}
function button(text: string) {
  return [...container.querySelectorAll("button")].find((item) => item.textContent === text)!;
}
async function click(text: string) {
  await act(async () => button(text).click());
}
it("loads account-scoped invitations and waits for explicit confirmation before acceptance", async () => {
  await render();
  expect(container.textContent).toContain("Toán 12A");
  expect(mocks.accept).not.toHaveBeenCalled();
  await click("Xem lời mời Toán 12A");
  expect(container.querySelector("dialog")?.textContent).toContain("Tham gia lớp Toán 12A?");
  await click("Chấp nhận lời mời");
  expect(mocks.accept.mock.calls[0].slice(1, 4)).toEqual([
    session,
    "student-workspace",
    "invitation",
  ]);
  expect(mocks.changed).toHaveBeenCalledWith("classroom");
  expect(container.querySelector('[aria-live="polite"]')?.textContent).toContain(
    "Bạn đã tham gia lớp Toán 12A.",
  );
});
it("reports closure/expiry errors and prevents a double acceptance", async () => {
  await render();
  await click("Xem lời mời Toán 12A");
  let reject!: (error: Error) => void;
  mocks.accept.mockReturnValueOnce(
    new Promise((_, fail) => {
      reject = fail;
    }),
  );
  await act(async () => {
    button("Chấp nhận lời mời").click();
    button("Chấp nhận lời mời").click();
  });
  expect(mocks.accept).toHaveBeenCalledOnce();
  await act(async () => reject(new Error("Lời mời đã hết hạn.")));
  expect(container.querySelector('[role="alert"]')?.textContent).toBe("Lời mời đã hết hạn.");
  expect(mocks.changed).not.toHaveBeenCalled();
});
it("shows empty/loading states and denies users without a student workspace", async () => {
  let resolve!: (value: typeof page) => void;
  mocks.list.mockReturnValueOnce(
    new Promise((done) => {
      resolve = done;
    }),
  );
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đang tải lời mời");
  await act(async () => resolve({ ...page, items: [] }));
  expect(container.textContent).toContain("Không có lời mời còn hiệu lực.");
  await render({ ...session, user: { ...session.user, memberships: [] } });
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("tư cách học sinh");
});
