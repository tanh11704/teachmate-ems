// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { SubscriptionsPage } from "./SubscriptionsPage";
import type { SubscriptionDetail, WorkspaceSubscriptions } from "./api";

const mocks = vi.hoisted(() => ({ search: vi.fn(), workspace: vi.fn() }));
vi.mock("../rbac/api", () => ({ searchAccounts: mocks.search }));
vi.mock("./api", () => ({ subscriptionsApi: () => ({ workspaceSubscriptions: mocks.workspace }) }));
const summary = {
  id: "s",
  workspaceId: "w",
  planCode: "TEST",
  planName: "Gói thử",
  status: "ACTIVE",
  effectiveStatus: "ACTIVE",
  termStartsAt: "2026-11-01T03:00:00Z",
  termEndsAt: "2026-12-01T03:00:00Z",
  endedAt: null,
  revision: 2,
} as const;
const detail: SubscriptionDetail = {
  ...summary,
  invoices: [
    {
      id: "i",
      subscriptionId: "s",
      period: { startsAt: summary.termStartsAt, endsAt: summary.termEndsAt },
      status: "PENDING",
      amountVnd: null,
      paymentReference: null,
      note: null,
      recordedBy: null,
      recordedAt: null,
    },
  ],
  changes: [
    {
      id: "c",
      actorAccountId: "actor",
      changeType: "ACTIVATED",
      fromStatus: "TRIAL",
      toStatus: "ACTIVE",
      reason: "Bắt đầu kỳ mới",
      previousValue: null,
      newValue: {},
      changedAt: summary.termStartsAt,
    },
  ],
};
const data: WorkspaceSubscriptions = {
  workspace: { id: "w", kind: "PERSONAL" },
  open: detail,
  history: [summary, { ...summary, id: "old", status: "CANCELLED", effectiveStatus: "CANCELLED" }],
};
let container: HTMLDivElement;
let root: Root;
beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  vi.resetAllMocks();
  mocks.search.mockResolvedValue([
    {
      id: "a",
      email: "chu@example.test",
      workspaces: [
        { id: "w", name: "Cá nhân", roles: ["TEACHER"] },
        { id: "other", name: "Tài khoản", roles: ["STUDENT"] },
      ],
    },
  ]);
  mocks.workspace.mockResolvedValue(data);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function render(token = "token") {
  await act(async () => root.render(<SubscriptionsPage token={token} />));
}
async function search() {
  await render();
  const input = container.querySelector("input")!;
  await act(async () => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set?.call(
      input,
      "chu@example.test",
    );
    input.dispatchEvent(new Event("input", { bubbles: true }));
  });
  await act(async () => {
    container
      .querySelector("form")
      ?.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
}
async function choose(name = "Cá nhân") {
  await act(async () => {
    [...container.querySelectorAll("button")]
      .find((button) => button.textContent?.includes(name))
      ?.click();
  });
}
it("searches, selects on demand and displays read-only details/history in Vietnamese time", async () => {
  await search();
  expect(mocks.search).toHaveBeenCalledWith("token", "chu@example.test");
  expect(mocks.workspace).not.toHaveBeenCalled();
  expect(container.textContent).toContain("Tài khoản — STUDENT");
  await choose();
  expect(mocks.workspace).toHaveBeenCalledWith("w");
  for (const text of [
    "Gói thử",
    "Đang dùng",
    "Revision: 2",
    "10:00",
    "Chưa xác nhận thanh toán",
    "Chờ thanh toán",
    "Bắt đầu kỳ mới",
    "Đã hủy",
  ])
    expect(container.textContent).toContain(text);
  expect(container.querySelectorAll("form")).toHaveLength(1);
});
it("shows open null and overdue persisted ACTIVE separately", async () => {
  mocks.workspace.mockResolvedValueOnce({ ...data, open: null });
  await search();
  await choose();
  expect(container.textContent).toContain("Chưa có đăng ký dịch vụ đang mở.");
  mocks.workspace.mockResolvedValueOnce({
    ...data,
    open: { ...detail, effectiveStatus: "EXPIRED" },
  });
  await choose();
  expect(container.textContent).toContain("Trạng thái lưu: Đang dùng");
  expect(container.textContent).toContain("Đã hết hạn");
});
it("shows not-applicable neutrally, but other API errors as alerts", async () => {
  mocks.workspace.mockRejectedValueOnce(new ApiError(422, { code: "SUBSCRIPTION_NOT_APPLICABLE" }));
  await search();
  await choose("Tài khoản");
  expect(container.querySelector('[role="alert"]')).toBeNull();
  expect(container.querySelector('[role="status"]')?.textContent).toBe(
    "Workspace này là loại tài khoản/nền tảng, không áp dụng gói dịch vụ.",
  );
  mocks.workspace.mockRejectedValueOnce(new ApiError(403, { detail: "Không có quyền" }));
  await choose();
  expect(container.querySelector('[role="alert"]')?.textContent).toBe("Không có quyền");
});
it("ignores old workspace responses and clears state on token change", async () => {
  let resolve!: (value: WorkspaceSubscriptions) => void;
  mocks.workspace.mockReturnValueOnce(
    new Promise<WorkspaceSubscriptions>((done) => {
      resolve = done;
    }),
  );
  await search();
  await choose();
  expect(container.textContent).toContain("Đang tải");
  mocks.workspace.mockResolvedValueOnce({
    ...data,
    workspace: { id: "other", kind: "PERSONAL" },
    open: { ...detail, workspaceId: "other", planName: "Gói mới" },
  });
  await choose("Tài khoản");
  await act(async () => resolve({ ...data, open: { ...detail, planName: "Dữ liệu cũ" } }));
  expect(container.textContent).toContain("Gói mới");
  expect(container.textContent).not.toContain("Dữ liệu cũ");
  await render("new-token");
  expect(container.textContent).not.toContain("Gói mới");
});
