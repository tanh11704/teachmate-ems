// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession, Membership } from "@teachmate/auth";
import type { OrganizationMember } from "./api";
import { MemberDirectory } from "./MemberDirectory";
const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  role: vi.fn(),
  status: vi.fn(),
  history: vi.fn(),
}));
vi.mock("./api", () => ({
  listMembers: mocks.list,
  changeMemberRole: mocks.role,
  changeMemberStatus: mocks.status,
  listMemberHistory: mocks.history,
}));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "actor", email: "actor@example.test", avatarUrl: "", memberships: [] },
};
const workspace: Membership = {
  workspaceId: "organization",
  workspaceName: "Trường",
  workspaceType: "ORGANIZATION",
  roles: ["ORG_MANAGER"],
  permissions: ["MEMBERSHIP_MANAGE", "MEMBERSHIP_READ"],
};
const teacher: OrganizationMember = {
  membershipId: "member",
  accountId: "teacher",
  email: "teacher@example.test",
  displayName: "Minh An",
  role: "TEACHER",
  status: "ACTIVE",
  createdAt: "2026-10-27T00:00:00Z",
};
let root: Root;
let container: HTMLDivElement;
beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
  mocks.list.mockResolvedValue([teacher]);
  mocks.history.mockResolvedValue([]);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function render(canManage = true, selected = workspace) {
  await act(async () =>
    root.render(<MemberDirectory session={session} workspace={selected} canManage={canManage} />),
  );
}
async function click(label: string, scope: ParentNode = container) {
  const button = Array.from(scope.querySelectorAll("button")).find((item) =>
    item.textContent?.startsWith(label),
  );
  expect(button).toBeTruthy();
  await act(async () => button!.click());
}
async function reason(value: string) {
  const textarea = container.querySelector("textarea")!;
  await act(async () => {
    Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, "value")!.set!.call(
      textarea,
      value,
    );
    textarea.dispatchEvent(new Event("input", { bubbles: true }));
  });
}
it("shows loading, empty and permission denied states", async () => {
  mocks.list.mockReturnValue(new Promise(() => {}));
  await render();
  expect(container.textContent).toContain("Đang tải thành viên");
  mocks.list.mockResolvedValue([]);
  await render(false, { ...workspace, workspaceId: "empty" });
  expect(container.textContent).toContain("Chưa có thành viên");
  expect(container.textContent).toContain("chế độ chỉ xem");
  mocks.list.mockRejectedValue(new ApiError(403, { detail: "Không có quyền" }));
  await render(false, { ...workspace, workspaceId: "denied" });
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Bạn không có quyền xem thành viên",
  );
});
it("hides self and privileged mutations from managers while keeping history readable", async () => {
  mocks.list.mockResolvedValue([
    { ...teacher, membershipId: "self", accountId: "actor" },
    { ...teacher, membershipId: "owner", role: "ORG_OWNER" },
    { ...teacher, membershipId: "manager", role: "ORG_MANAGER" },
    teacher,
  ]);
  await render();
  expect(
    Array.from(container.querySelectorAll("button")).filter(
      (item) => item.textContent === "Đổi vai trò",
    ),
  ).toHaveLength(1);
  expect(
    Array.from(container.querySelectorAll("button")).filter((item) =>
      item.textContent?.startsWith("Lịch sử"),
    ),
  ).toHaveLength(4);
});
it("requires a labelled reason, prevents double submits and displays server errors", async () => {
  await render();
  await click("Đình chỉ");
  expect(container.querySelector('label[for="member-reason"]')?.textContent).toContain("bắt buộc");
  expect(container.querySelector("textarea")?.maxLength).toBe(500);
  const confirm = Array.from(container.querySelectorAll("button")).find(
    (item) => item.textContent === "Xác nhận",
  )!;
  expect(confirm.disabled).toBe(true);
  await reason("Tạm nghỉ");
  let rejectChange: (reason: unknown) => void = () => {};
  mocks.status.mockReturnValue(
    new Promise((_, reject) => {
      rejectChange = reject;
    }),
  );
  await act(async () =>
    container
      .querySelector("form")!
      .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(mocks.status).toHaveBeenCalledWith(
    expect.any(String),
    session,
    "organization",
    "member",
    "SUSPENDED",
    "Tạm nghỉ",
  );
  expect(container.querySelector('button[type="submit"]')?.textContent).toContain("Đang lưu");
  await act(async () =>
    rejectChange(
      new ApiError(409, { detail: "Trạng thái thành viên không cho phép thao tác này." }),
    ),
  );
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Trạng thái thành viên không cho phép",
  );
});
it("offers only allowed roles and updates the row after saving", async () => {
  await render();
  await click("Đổi vai trò");
  expect(Array.from(container.querySelectorAll("option")).map((item) => item.value)).toEqual([
    "REVIEWER",
  ]);
  await reason("Phân công mới");
  mocks.role.mockResolvedValue({ ...teacher, role: "REVIEWER" });
  await act(async () =>
    container
      .querySelector("form")!
      .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(mocks.role).toHaveBeenCalledWith(
    expect.any(String),
    session,
    "organization",
    "member",
    "REVIEWER",
    "Phân công mới",
  );
  expect(container.textContent).toContain("Người duyệt");
});
it("shows actor, reason and localized history", async () => {
  mocks.history.mockResolvedValue([
    {
      id: "change",
      membershipId: "member",
      actorAccountId: "actor",
      actorEmail: "owner@example.test",
      changeType: "ROLE_CHANGED",
      previousRole: "TEACHER",
      newRole: "REVIEWER",
      previousStatus: "ACTIVE",
      newStatus: "ACTIVE",
      reason: "Phân công mới",
      changedAt: "2026-10-27T01:00:00Z",
    },
  ]);
  await render();
  await click("Lịch sử");
  expect(mocks.history).toHaveBeenCalledWith(expect.any(String), session, "organization", "member");
  expect(container.textContent).toContain("owner@example.test");
  expect(container.textContent).toContain("Phân công mới");
  expect(container.textContent).toContain("Giáo viên → Người duyệt");
  expect(container.querySelector("time")?.textContent).toContain("08:00");
});
it("shows read-only members and an empty history without mutations", async () => {
  await render(false);
  expect(container.textContent).not.toContain("Đình chỉ");
  await click("Lịch sử");
  expect(container.textContent).toContain("Chưa có thay đổi nào");
});
