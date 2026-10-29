// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { AccessControlAuditEvent, AccessControlAuditPage } from "../rbac/api";
import { AuditLog } from "./AuditLog";
const mocks = vi.hoisted(() => ({ list: vi.fn(), roles: vi.fn() }));
vi.mock("../rbac/api", () => ({ listAuditEvents: mocks.list, listRoles: mocks.roles }));
const event: AccessControlAuditEvent = {
  id: "event-1",
  changeType: "ROLE_PERMISSIONS_REPLACED",
  actorAccountId: "actor",
  actorEmail: "admin@example.test",
  roleCode: "REVIEWER",
  targetAccountId: null,
  targetEmail: null,
  workspaceId: null,
  workspaceName: null,
  previousValue: { permissions: ["QUESTION_READ"] },
  newValue: { permissions: ["QUESTION_REVIEW"] },
  changedAt: "2026-10-28T01:00:00Z",
};
const page: AccessControlAuditPage = { items: [event], nextCursor: null, hasMore: false };
let root: Root;
let container: HTMLDivElement;
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
  mocks.roles.mockResolvedValue([{ code: "REVIEWER", name: "Người duyệt" }]);
  mocks.list.mockResolvedValue(page);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function render() {
  await act(async () => root.render(<AuditLog token="test" />));
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((done, fail) => {
    resolve = done;
    reject = fail;
  });
  return { promise, resolve, reject };
}
it("renders loading then Vietnamese diff and Vietnam local time", async () => {
  const pending = deferred<AccessControlAuditPage>();
  mocks.list.mockReturnValue(pending.promise);
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đang tải nhật ký");
  await act(async () => pending.resolve(page));
  expect(container.textContent).toContain("Thay đổi quyền của vai trò");
  expect(container.textContent).toContain("admin@example.test");
  expect(container.textContent).toContain("+ QUESTION_REVIEW");
  expect(container.textContent).toContain("− QUESTION_READ");
  expect(container.querySelector("time")?.textContent).toContain("08:00");
  expect(container.querySelector("time")?.dateTime).toBe(event.changedAt);
});
it("renders empty state", async () => {
  mocks.list.mockResolvedValue({ items: [], nextCursor: null, hasMore: false });
  await render();
  expect(container.textContent).toContain("Chưa có thay đổi quyền nào.");
});
it("renders an error alert", async () => {
  mocks.list.mockRejectedValue(new Error("Không thể kết nối máy chủ."));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toBe("Không thể kết nối máy chủ.");
});
it("renders permission denied for 403", async () => {
  mocks.list.mockRejectedValue(new ApiError(403, { code: "ACCESS_DENIED" }));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Bạn không có quyền xem nhật ký quyền.",
  );
  expect(container.querySelector("article")).toBeNull();
});
it("appends the next page and disables the pending load-more button", async () => {
  mocks.list.mockResolvedValueOnce({ ...page, nextCursor: "next", hasMore: true });
  const pending = deferred<AccessControlAuditPage>();
  mocks.list.mockReturnValueOnce(pending.promise);
  await render();
  const button = [...container.querySelectorAll("button")].find(
    (b) => b.textContent === "Tải thêm",
  )!;
  await act(async () => button.click());
  expect(button.disabled).toBe(true);
  expect(button.textContent).toBe("Đang tải…");
  expect(mocks.list).toHaveBeenLastCalledWith("test", { roleCode: "", limit: 20, cursor: "next" });
  await act(async () =>
    pending.resolve({ ...page, items: [{ ...event, id: "event-2", actorEmail: null }] }),
  );
  expect(container.querySelectorAll("article")).toHaveLength(2);
  expect(container.textContent).toContain("Tài khoản không còn khả dụng");
});
it("applies selected role and replaces existing results", async () => {
  await render();
  mocks.list.mockResolvedValue({ ...page, items: [] });
  const select = container.querySelector("select")!;
  await act(async () => {
    select.value = "REVIEWER";
    select.dispatchEvent(new Event("change", { bubbles: true }));
  });
  await act(async () =>
    container
      .querySelector("form")!
      .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(mocks.list).toHaveBeenLastCalledWith("test", { roleCode: "REVIEWER", limit: 20 });
  expect(container.querySelectorAll("article")).toHaveLength(0);
});

it.each(["before", "after"])(
  "keeps a roles lookup failure separate when it finishes %s the audit list",
  async (order) => {
    const roles = deferred<never>();
    const audit = deferred<AccessControlAuditPage>();
    mocks.roles.mockReturnValue(roles.promise);
    mocks.list.mockReturnValue(audit.promise);
    await render();
    if (order === "before")
      await act(async () => roles.reject(new ApiError(403, { code: "ACCESS_DENIED" })));
    await act(async () => audit.resolve(page));
    if (order === "after")
      await act(async () => roles.reject(new Error("Vai trò tạm thời không khả dụng.")));
    expect(container.querySelector("#audit-roles-error")?.textContent).toContain(
      "Không tải được danh sách vai trò",
    );
    expect(container.querySelector("select")?.getAttribute("aria-describedby")).toBe(
      "audit-roles-error",
    );
    expect(container.querySelectorAll("article")).toHaveLength(1);
    expect(container.textContent).not.toContain("Bạn không có quyền xem nhật ký quyền.");
    // Refreshing the audit filter must not erase the independent role lookup error.
    await act(async () => container.querySelector("form")!.requestSubmit());
    expect(container.querySelector("#audit-roles-error")).not.toBeNull();
  },
);
it("shows a load-more failure next to its action, keeps items and allows retry", async () => {
  mocks.list.mockResolvedValueOnce({ ...page, nextCursor: "next", hasMore: true });
  mocks.list.mockRejectedValueOnce(new Error("Không thể tải thêm nhật ký."));
  await render();
  const button = [...container.querySelectorAll("button")].find(
    (b) => b.textContent === "Tải thêm",
  )!;
  await act(async () => button.click());
  const alert = container.querySelector("#audit-load-more-error")!;
  expect(alert.textContent).toBe("Không thể tải thêm nhật ký.");
  expect(alert.previousElementSibling?.querySelectorAll("article")).toHaveLength(1);
  expect(button.getAttribute("aria-describedby")).toBe(alert.id);
  expect(button.disabled).toBe(false);
  mocks.list.mockResolvedValueOnce({ ...page, items: [{ ...event, id: "event-2" }] });
  await act(async () => button.click());
  expect(container.querySelector("#audit-load-more-error")).toBeNull();
  expect(container.querySelectorAll("article")).toHaveLength(2);
});

it("keeps the roles error outside the select label and filter row", async () => {
  mocks.roles.mockRejectedValue(new Error("Vai trò tạm thời không khả dụng."));
  await render();
  const select = container.querySelector("select")!;
  const error = container.querySelector("#audit-roles-error")!;
  expect(select.closest("label")?.contains(error)).toBe(false);
  expect(container.querySelector("form")?.contains(error)).toBe(false);
  expect(select.getAttribute("aria-describedby")).toBe(error.id);
});
it("renders portal changes with Vietnamese names", async () => {
  mocks.list.mockResolvedValue({
    ...page,
    items: [
      {
        ...event,
        changeType: "ROLE_UPDATED",
        previousValue: { portal: "EDUCATOR" },
        newValue: { portal: "ADMIN" },
      },
    ],
  });
  await render();
  expect(container.textContent).toContain("Giáo viên → Quản trị");
  expect(container.textContent).not.toContain("EDUCATOR");
});
