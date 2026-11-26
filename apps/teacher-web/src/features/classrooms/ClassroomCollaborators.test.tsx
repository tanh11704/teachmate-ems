// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { Classroom, ClassroomCollaborator } from "./api";
import { ClassroomCollaborators } from "./ClassroomCollaborators";

const mocks = vi.hoisted(() => ({ list: vi.fn(), invite: vi.fn(), revoke: vi.fn() }));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  listCollaborators: mocks.list,
  inviteCollaborator: mocks.invite,
  revokeCollaborator: mocks.revoke,
}));

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "owner", email: "owner@example.test", avatarUrl: "", memberships: [] },
};
const classroom: Classroom = {
  id: "classroom",
  workspaceId: "workspace",
  name: "Toán 12A",
  subject: "Toán",
  gradeLevel: "12",
  joinCode: "ABCD2345",
  status: "ACTIVE",
  createdAt: "2026-11-01T00:00:00Z",
  updatedAt: "2026-11-01T00:00:00Z",
  myRole: "OWNER",
  canManage: true,
  canManageCollaborators: true,
};
const active: ClassroomCollaborator = {
  id: "grant-active",
  classroomId: "classroom",
  role: "CO_TEACHER",
  status: "ACTIVE",
  displayName: "Thầy Minh",
  maskedEmail: "mi***@example.test",
  invitedAt: "2026-11-20T00:00:00Z",
  expiresAt: "2026-11-27T00:00:00Z",
  respondedAt: "2026-11-21T00:00:00Z",
};
let container: HTMLDivElement;
let root: Root;

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.list.mockResolvedValue({
    owner: { displayName: "Cô Lan", maskedEmail: "la***@example.test" },
    items: [active],
  });
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

async function render(item: Classroom = classroom, canAdminister = true) {
  await act(async () =>
    root.render(
      <ClassroomCollaborators
        session={session}
        tenantId="workspace"
        classroom={item}
        canAdminister={canAdminister}
      />,
    ),
  );
}
function button(label: string, scope: ParentNode = container) {
  const found = [...scope.querySelectorAll("button")].find(
    (item) => item.textContent === label || item.getAttribute("aria-label") === label,
  );
  expect(found, label).toBeTruthy();
  return found!;
}
async function submitInvite(email: string, role = "CO_TEACHER") {
  const input = container.querySelector<HTMLInputElement>("#collaborator-email")!;
  const select = container.querySelector<HTMLSelectElement>("#collaborator-role")!;
  input.value = email;
  select.value = role;
  await act(async () =>
    input.form!.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
}

it("shows the owner card, the active collaborator and lets the owner invite with a pending state", async () => {
  let resolveInvite: (value: ClassroomCollaborator) => void = () => {};
  mocks.invite.mockReturnValue(
    new Promise<ClassroomCollaborator>((resolve) => {
      resolveInvite = resolve;
    }),
  );
  await render();
  expect(mocks.list).toHaveBeenCalledWith(expect.any(String), session, "workspace", "classroom");
  expect(container.textContent).toContain("Cô Lan");
  expect(container.textContent).toContain("Chủ lớp");
  expect(container.textContent).toContain("Thầy Minh");
  expect(container.textContent).toContain("Đồng giáo viên");
  await submitInvite("  TroGiang@Example.test ", "ASSISTANT");
  expect(mocks.invite).toHaveBeenCalledWith(expect.any(String), session, "workspace", "classroom", {
    email: "trogiang@example.test",
    role: "ASSISTANT",
  });
  const submit = container.querySelector<HTMLButtonElement>('button[type="submit"]')!;
  expect(submit.textContent).toBe("Đang gửi…");
  expect(submit.disabled).toBe(true);
  await act(async () =>
    resolveInvite({
      ...active,
      id: "grant-pending",
      role: "ASSISTANT",
      status: "PENDING",
      displayName: "Bạn Hà",
      maskedEmail: "tr***@example.test",
      respondedAt: null,
    }),
  );
  expect(container.querySelector('[role="status"]')!.textContent).toBe(
    "Đã gửi lời mời tới tr***@example.test.",
  );
  expect(container.textContent).toContain("Chờ chấp nhận");
  expect(container.textContent).toContain("Trợ giảng");
  expect(container.textContent).toMatch(/Hết hạn \d/);
});

it("blocks an invalid email locally and shows a business 422 next to the email field", async () => {
  await render();
  await submitInvite("not-an-email");
  expect(mocks.invite).not.toHaveBeenCalled();
  expect(container.querySelector("#collaborator-email-error")!.textContent).toContain(
    "email hợp lệ",
  );
  mocks.invite.mockRejectedValue(
    new ApiError(422, {
      code: "CLASSROOM_COLLABORATOR_NOT_ELIGIBLE",
      detail: "Không thể mời tài khoản này làm giáo viên cộng tác.",
      errors: [{ field: "/email", code: "NOT_ELIGIBLE", message: "Không hợp lệ." }],
    }),
  );
  await submitInvite("other@example.test");
  const error = container.querySelector("#collaborator-email-error")!;
  expect(error.getAttribute("role")).toBe("alert");
  expect(error.textContent).toBe("Không thể mời tài khoản này làm giáo viên cộng tác.");
  expect(container.querySelector("#collaborator-email")!.getAttribute("aria-invalid")).toBe("true");
});

it("shows a 409 duplicate as a form-level alert", async () => {
  mocks.invite.mockRejectedValue(
    new ApiError(409, {
      code: "CLASSROOM_COLLABORATOR_EXISTS",
      detail: "Giáo viên này đã được mời vào lớp.",
    }),
  );
  await render();
  await submitInvite("co@example.test");
  expect(container.querySelector("#collaborator-email-error")).toBeNull();
  expect(container.textContent).toContain("Giáo viên này đã được mời vào lớp.");
});

it("requires a named confirmation to revoke and guards the dialog while busy", async () => {
  let resolveRevoke: (value: unknown) => void = () => {};
  mocks.revoke.mockReturnValue(
    new Promise((resolve) => {
      resolveRevoke = resolve;
    }),
  );
  await render();
  await act(async () => button("Thu hồi quyền của Thầy Minh").click());
  const dialog = container.querySelector("dialog")!;
  expect(dialog.textContent).toContain("Thu hồi quyền của Thầy Minh?");
  expect(dialog.textContent).toContain("ngay lập tức");
  expect(mocks.revoke).not.toHaveBeenCalled();
  await act(async () => button("Thu hồi quyền", dialog).click());
  expect(mocks.revoke).toHaveBeenCalledWith(
    expect.any(String),
    session,
    "workspace",
    "classroom",
    "grant-active",
  );
  const pending = button("Đang xử lý…", dialog);
  expect(pending.disabled).toBe(true);
  expect(button("Hủy", dialog).disabled).toBe(true);
  await act(async () => pending.click());
  expect(mocks.revoke).toHaveBeenCalledOnce();
  await act(async () => resolveRevoke({ ...active, status: "REVOKED" }));
  expect(container.querySelector("dialog")).toBeNull();
  expect(container.textContent).toContain("Lớp chưa có giáo viên cộng tác.");
});

it("is read-only for co-teachers and assistants", async () => {
  await render({ ...classroom, myRole: "ASSISTANT", canManageCollaborators: false }, false);
  expect(container.textContent).toContain("Thầy Minh");
  expect(container.querySelector("#collaborator-email")).toBeNull();
  expect(container.querySelector('[aria-label^="Thu hồi quyền"]')).toBeNull();
  expect(container.textContent).toContain(
    "Chỉ chủ lớp hoặc quản trị tổ chức được mời và thu hồi quyền.",
  );
});

it("explains that an archived class cannot take new collaborators", async () => {
  await render({ ...classroom, status: "ARCHIVED" });
  expect(container.querySelector("#collaborator-email")).toBeNull();
  expect(container.textContent).toContain("Lớp đã lưu trữ không thể mời thêm giáo viên.");
});

it("renders loading, empty and error states with a retry", async () => {
  let resolveList: (value: unknown) => void = () => {};
  mocks.list.mockReturnValueOnce(
    new Promise((resolve) => {
      resolveList = resolve;
    }),
  );
  await render();
  expect(container.querySelector('[role="status"]')!.textContent).toBe(
    "Đang tải giáo viên cộng tác…",
  );
  await act(async () => resolveList({ owner: null, items: [] }));
  expect(container.textContent).toContain("Chưa cập nhật tên");
  expect(container.textContent).toContain("Lớp chưa có giáo viên cộng tác.");
  await act(async () => root.unmount());
  root = createRoot(container);
  mocks.list.mockRejectedValueOnce(new Error("Không tìm thấy lớp học."));
  await render();
  expect(container.querySelector('[role="alert"]')!.textContent).toContain(
    "Không tìm thấy lớp học.",
  );
  await act(async () => button("Thử lại").click());
  expect(mocks.list).toHaveBeenCalledTimes(3);
  expect(container.textContent).toContain("Thầy Minh");
});
