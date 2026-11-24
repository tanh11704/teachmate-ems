// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { PlatformAdminPage } from "./PlatformAdminPage";
import type {
  AccountScope,
  AdminAccountSummary,
  AdminTenantSummary,
  PlatformAdminAction,
  TenantScope,
} from "./api";

const mocks = vi.hoisted(() => ({
  searchAccounts: vi.fn(),
  searchTenants: vi.fn(),
  accountScope: vi.fn(),
  tenantScope: vi.fn(),
  changeLock: vi.fn(),
  actions: vi.fn(),
}));
vi.mock("./api", () => ({ platformAdminApi: () => mocks }));

const account: AdminAccountSummary = {
  id: "acc-1",
  email: "an.nguyen@example.test",
  displayName: "Nguyễn An",
  status: "ACTIVE",
  createdAt: "2026-11-01T03:00:00Z",
  activeWorkspaceCount: 2,
};
const accountScope = (status = account.status): AccountScope => ({
  summary: { ...account, status },
  platformAdmin: false,
  memberships: [
    {
      workspaceId: "ws-1",
      workspaceName: "Trung tâm Ánh Dương",
      workspaceType: "ORGANIZATION",
      workspaceStatus: "ACTIVE",
      role: "TEACHER",
      membershipStatus: "ACTIVE",
    },
  ],
  effectivePermissionsByWorkspace: { "ws-1": ["QUESTION_READ"] },
  latestAction: null,
});
const tenant: AdminTenantSummary = {
  id: "ws-9",
  name: "Nền tảng TeachMate",
  slug: "platform",
  type: "PLATFORM",
  status: "ACTIVE",
  activeMemberCount: 1,
  createdAt: "2026-10-01T03:00:00Z",
};
const action: PlatformAdminAction = {
  id: "act-1",
  actionType: "ACCOUNT_LOCKED",
  actor: { id: "admin", email: "admin@example.test" },
  targetAccountId: "acc-1",
  targetAccountEmail: account.email,
  targetWorkspaceId: null,
  targetWorkspaceName: null,
  previousStatus: "ACTIVE",
  newStatus: "SUSPENDED",
  reason: "Đăng nhập bất thường",
  occurredAt: "2026-11-24T02:00:00Z",
};

let container: HTMLDivElement;
let root: Root;
beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  vi.resetAllMocks();
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.searchAccounts.mockResolvedValue([account]);
  mocks.accountScope.mockResolvedValue(accountScope());
  mocks.actions.mockResolvedValue({ items: [], nextCursor: null, hasMore: false });
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((done, fail) => {
    resolve = done;
    reject = fail;
  });
  return { promise, resolve, reject };
}
const render = () =>
  act(async () => root.render(<PlatformAdminPage token="t" currentAccountId="admin" />));
const buttons = (scope: ParentNode = document) => [...scope.querySelectorAll("button")];
const button = (text: string, scope: ParentNode = document) => {
  const found = buttons(scope).find((item) => item.textContent?.trim() === text);
  expect(found, text).toBeDefined();
  return found!;
};
async function type(element: HTMLInputElement | HTMLTextAreaElement, value: string) {
  const proto = Object.getPrototypeOf(element) as object;
  await act(async () => {
    Object.getOwnPropertyDescriptor(proto, "value")?.set?.call(element, value);
    element.dispatchEvent(new Event("input", { bubbles: true }));
  });
}
async function search(text = "an.nguyen") {
  const panel = container.querySelector('[role="tabpanel"]:not([hidden])')!;
  await type(panel.querySelector("input")!, text);
  await act(async () => panel.querySelector("form")!.requestSubmit());
}
async function openScope() {
  await search();
  await act(async () => button("Xem phạm vi", container.querySelector("table")!).click());
}

it("validates the query, shows loading then results with status badge", async () => {
  await render();
  expect(container.textContent).toContain("Bắt đầu tìm kiếm");
  await search("a");
  expect(mocks.searchAccounts).not.toHaveBeenCalled();
  expect(container.textContent).toContain("Nhập ít nhất 2 ký tự");
  const pending = deferred<AdminAccountSummary[]>();
  mocks.searchAccounts.mockReturnValue(pending.promise);
  await search();
  expect(mocks.searchAccounts).toHaveBeenCalledWith({ q: "an.nguyen", limit: 20 });
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đang tìm kiếm");
  expect(button("Đang tìm…", container).disabled).toBe(true);
  await act(async () => pending.resolve([account]));
  expect(container.querySelector("table")?.textContent).toContain("an.nguyen@example.test");
  expect(container.querySelector("table")?.textContent).toContain("Đang hoạt động");
});

it("shows the empty state and a permission-denied panel on 403", async () => {
  await render();
  mocks.searchAccounts.mockResolvedValueOnce([]);
  await search();
  expect(container.textContent).toContain("Không tìm thấy kết quả");
  mocks.searchAccounts.mockRejectedValueOnce(
    new ApiError(403, { code: "PLATFORM_ADMIN_REQUIRED", detail: "Bạn không có quyền." }),
  );
  await search();
  expect(container.textContent).toContain("Bạn không có quyền quản trị nền tảng");
});

it("shows an error with retry", async () => {
  await render();
  mocks.searchAccounts.mockRejectedValueOnce(new ApiError(500, { detail: "Máy chủ bận." }));
  await search();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("Máy chủ bận.");
  await act(async () => button("Thử lại", container).click());
  expect(mocks.searchAccounts).toHaveBeenCalledTimes(2);
  expect(container.querySelector("table")).not.toBeNull();
});

it("opens the scope panel with memberships and permissions", async () => {
  await render();
  await openScope();
  expect(mocks.accountScope).toHaveBeenCalledWith("acc-1");
  const dialog = document.querySelector("dialog")!;
  expect(dialog.textContent).toContain("Trung tâm Ánh Dương");
  expect(dialog.textContent).toContain("Giáo viên");
  expect(dialog.textContent).toContain("QUESTION_READ");
  expect(dialog.textContent).toContain("Chưa có thao tác khóa/mở khóa");
  expect(mocks.actions).toHaveBeenCalledWith({ accountId: "acc-1", limit: 10 });
});

it("refuses to submit a lock without a reason", async () => {
  await render();
  await openScope();
  await act(async () => button("Khóa tài khoản").click());
  const dialogs = document.querySelectorAll("dialog");
  const lockDialog = dialogs[dialogs.length - 1]!;
  expect(lockDialog.textContent).toContain("Tất cả phiên đăng nhập sẽ bị thu hồi");
  await act(async () => button("Khóa tài khoản", lockDialog).click());
  expect(mocks.changeLock).not.toHaveBeenCalled();
  expect(lockDialog.textContent).toContain("Vui lòng nhập lý do.");
  expect(lockDialog.querySelector("textarea")?.getAttribute("aria-invalid")).toBe("true");
});

it("disables buttons while pending and keeps a 409 message inside the dialog", async () => {
  await render();
  await openScope();
  await act(async () => button("Khóa tài khoản").click());
  const lockDialog = [...document.querySelectorAll("dialog")].at(-1)!;
  await type(lockDialog.querySelector("textarea")!, "  Đăng nhập bất thường  ");
  const pending = deferred<PlatformAdminAction>();
  mocks.changeLock.mockReturnValue(pending.promise);
  await act(async () => button("Khóa tài khoản", lockDialog).click());
  expect(mocks.changeLock).toHaveBeenCalledWith("accounts", "acc-1", true, "Đăng nhập bất thường");
  expect(button("Đang xử lý…", lockDialog).disabled).toBe(true);
  expect(button("Hủy", lockDialog).disabled).toBe(true);
  await act(async () =>
    pending.reject(
      new ApiError(409, {
        code: "LAST_PLATFORM_ADMIN",
        detail: "Không thể khóa quản trị viên nền tảng cuối cùng.",
      }),
    ),
  );
  expect(lockDialog.isConnected).toBe(true);
  expect(lockDialog.querySelector('[role="alert"]')?.textContent).toContain(
    "Không thể khóa quản trị viên nền tảng cuối cùng.",
  );
});

it("refreshes the scope and the result badge after a successful lock", async () => {
  await render();
  await openScope();
  await act(async () => button("Khóa tài khoản").click());
  const lockDialog = [...document.querySelectorAll("dialog")].at(-1)!;
  await type(lockDialog.querySelector("textarea")!, "Đăng nhập bất thường");
  mocks.changeLock.mockResolvedValue(action);
  mocks.accountScope.mockResolvedValue({ ...accountScope("SUSPENDED"), latestAction: action });
  mocks.actions.mockResolvedValue({ items: [action], nextCursor: null, hasMore: false });
  await act(async () => button("Khóa tài khoản", lockDialog).click());
  expect(lockDialog.isConnected).toBe(false);
  const panel = document.querySelector("dialog")!;
  expect(panel.querySelector('[role="status"]')?.textContent).toContain("Đã khóa tài khoản.");
  expect(panel.textContent).toContain("Lý do: Đăng nhập bất thường");
  expect(button("Mở khóa tài khoản", panel)).toBeDefined();
  expect(mocks.accountScope).toHaveBeenCalledTimes(2);
  expect(container.querySelector("table")?.textContent).toContain("Đã khóa");
});

it("disables self-lock and PLATFORM tenant lock with an explanation", async () => {
  mocks.searchAccounts.mockResolvedValue([{ ...account, id: "admin" }]);
  mocks.accountScope.mockResolvedValue({
    ...accountScope(),
    summary: { ...account, id: "admin" },
  });
  await render();
  await openScope();
  let panel = document.querySelector("dialog")!;
  expect(button("Khóa tài khoản", panel).disabled).toBe(true);
  expect(panel.textContent).toContain("Bạn không thể tự khóa tài khoản của mình.");
  await act(async () =>
    panel.querySelector<HTMLButtonElement>('[aria-label="Đóng hộp thoại"]')!.click(),
  );

  mocks.searchTenants.mockResolvedValue([tenant]);
  const platformScope: TenantScope = {
    summary: tenant,
    memberCountsByRole: { SYSTEM_ADMIN: 1 },
    memberCountsByStatus: { ACTIVE: 1 },
    owners: [],
    latestAction: null,
  };
  mocks.tenantScope.mockResolvedValue(platformScope);
  await act(async () => button("Tenant", container).click());
  await search("platform");
  expect(mocks.searchTenants).toHaveBeenCalledWith({ q: "platform", limit: 20 });
  const tables = container.querySelectorAll("table");
  await act(async () => button("Xem phạm vi", tables[tables.length - 1]!).click());
  panel = document.querySelector("dialog")!;
  expect(mocks.tenantScope).toHaveBeenCalledWith("ws-9");
  expect(button("Khóa tenant", panel).disabled).toBe(true);
  expect(panel.textContent).toContain("Không thể khóa loại không gian làm việc này");
  expect(panel.textContent).toContain("Quản trị hệ thống");
});
