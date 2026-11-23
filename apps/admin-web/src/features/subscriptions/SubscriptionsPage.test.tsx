// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { SubscriptionsPage } from "./SubscriptionsPage";
import type { SubscriptionDetail, WorkspaceSubscriptions } from "./api";

const mocks = vi.hoisted(() => ({
  search: vi.fn(),
  workspace: vi.fn(),
  plans: vi.fn(),
  start: vi.fn(),
  transition: vi.fn(),
  payment: vi.fn(),
  voidInvoice: vi.fn(),
}));
vi.mock("../rbac/api", () => ({ searchAccounts: mocks.search }));
vi.mock("./api", () => ({
  subscriptionsApi: () => ({
    workspaceSubscriptions: mocks.workspace,
    start: mocks.start,
    transition: mocks.transition,
    recordPayment: mocks.payment,
    voidInvoice: mocks.voidInvoice,
  }),
}));
vi.mock("../plans/api", () => ({ plansApi: () => ({ plans: mocks.plans }) }));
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
  HTMLDialogElement.prototype.showModal = function (this: HTMLDialogElement) {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function (this: HTMLDialogElement) {
    this.open = false;
  };
  mocks.plans.mockResolvedValue(
    ["TEACHER", "CENTER", "ENTERPRISE"].map((audience) => ({
      code: audience,
      name: audience,
      audience,
    })),
  );
  mocks.start.mockResolvedValue(detail);
  mocks.payment.mockResolvedValue(detail);
  mocks.voidInvoice.mockResolvedValue(detail);
  mocks.transition.mockResolvedValue(detail);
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
  vi.restoreAllMocks();
});

async function save(
  fields: Record<string, string> = { reason: "  Kiểm thử  " },
  selector = 'section[aria-label="Thao tác đăng ký"] form',
) {
  const form = container.querySelector<HTMLFormElement>(selector)!;
  for (const [name, value] of Object.entries(fields)) {
    const input = form.elements.namedItem(name);
    if (input instanceof HTMLInputElement || input instanceof HTMLSelectElement)
      input.value = value;
  }
  await act(async () => {
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
}
it.each([
  [null, "PERSONAL", "Bắt đầu dùng thử,Kích hoạt"],
  ["EXPIRED", "PERSONAL", "Bắt đầu dùng thử,Kích hoạt"],
  ["TRIAL", "PERSONAL", "Kích hoạt,Hủy"],
  ["ACTIVE", "PERSONAL", "Gia hạn,Tạm dừng,Hủy"],
  ["PAUSED", "PERSONAL", "Tiếp tục,Hủy"],
  [null, "ORGANIZATION", "Bắt đầu dùng thử,Kích hoạt"],
])("actions use effective status %s and audience %s", async (status, kind, labels) => {
  mocks.workspace.mockResolvedValue({
    ...data,
    workspace: { id: "w", kind },
    open: status ? { ...detail, effectiveStatus: status } : null,
  });
  await search();
  await choose();
  expect(
    [...container.querySelectorAll('section[aria-label="Thao tác đăng ký"] > div button')]
      .map((button) => button.textContent)
      .join(","),
  ).toBe(labels);
  if (!status || status === "EXPIRED") {
    await choose("Bắt đầu dùng thử");
    expect(
      [...container.querySelectorAll("select option")].map((option) => option.textContent),
    ).toEqual(kind === "PERSONAL" ? ["Chọn gói", "TEACHER"] : ["Chọn gói", "CENTER", "ENTERPRISE"]);
    await save({ planCode: kind === "PERSONAL" ? "TEACHER" : "CENTER", reason: "Dùng thử" });
    expect(mocks.start).toHaveBeenCalledWith("w", {
      action: "TRIAL",
      planCode: kind === "PERSONAL" ? "TEACHER" : "CENTER",
      reason: "Dùng thử",
    });
  }
});
it("sends UTC and observed revision, locks duplicate submissions, then reloads", async () => {
  let resolve!: (value: SubscriptionDetail) => void;
  mocks.transition.mockReturnValueOnce(
    new Promise<SubscriptionDetail>((done) => {
      resolve = done;
    }),
  );
  await search();
  await choose();
  await choose("Gia hạn");
  await save({ reason: " Gia hạn ", termEndsAt: "2027-02-01T10:00" });
  await save();
  expect(mocks.transition).toHaveBeenCalledTimes(1);
  expect(mocks.transition).toHaveBeenCalledWith("s", {
    type: "RENEW",
    expectedRevision: 2,
    reason: "Gia hạn",
    termEndsAt: "2027-02-01T03:00:00.000Z",
  });
  expect(
    container
      .querySelector('section[aria-label="Thao tác đăng ký"] fieldset')
      ?.hasAttribute("disabled"),
  ).toBe(true);
  await act(async () => resolve(detail));
  expect(mocks.workspace).toHaveBeenCalledTimes(2);
});
it.each([
  "SUBSCRIPTION_REVISION_CONFLICT",
  "SUBSCRIPTION_TRANSITION_INVALID",
  "SUBSCRIPTION_ALREADY_OPEN",
  "VALIDATION_ERROR",
])("handles %s without hiding validation", async (code) => {
  const validation = code === "VALIDATION_ERROR";
  mocks.transition.mockRejectedValueOnce(
    new ApiError(validation ? 422 : 409, {
      code,
      detail: "Không thể lưu",
      errors: [{ field: "/reason", code: "INVALID", message: "Kiểm tra lý do" }],
    }),
  );
  await search();
  await choose();
  await choose("Tạm dừng");
  await save();
  expect(mocks.workspace).toHaveBeenCalledTimes(validation ? 1 : 2);
  expect(container.textContent).toContain(
    validation ? "Lý do: Kiểm tra lý do" : "Dữ liệu đã thay đổi, đã tải lại.",
  );
});
it.each([false, true])("cancel confirmation submits only when confirmed: %s", async (confirm) => {
  await search();
  await choose();
  await choose("Hủy");
  await save();
  expect(mocks.transition).not.toHaveBeenCalled();
  const button = [...container.querySelectorAll<HTMLButtonElement>("dialog button")].find(
    (item) => item.textContent === (confirm ? "Xác nhận hủy" : "Hủy"),
  );
  expect(button).toBeDefined();
  await act(async () => button?.click());
  expect(mocks.transition).toHaveBeenCalledTimes(confirm ? 1 : 0);
  if (confirm)
    expect(mocks.transition).toHaveBeenCalledWith("s", {
      type: "CANCEL",
      expectedRevision: 2,
      reason: "Kiểm thử",
    });
});
async function render(token = "token") {
  await act(async () => root.render(<SubscriptionsPage token={token} />));
}
const invoiceForm = 'section[aria-label="Hóa đơn"] form';
it.each([
  ["payment", false],
  ["payment", true],
  ["void", false],
  ["void", true],
] as const)("invoice %s confirmed=%s", async (mode, confirmed) => {
  await search();
  await choose();
  await choose(mode === "payment" ? "Ghi nhận đã trả" : "Hủy hóa đơn");
  const fields: Record<string, string> =
    mode === "payment"
      ? { paymentReference: " REF ", amountVnd: "0", note: " Ghi chú " }
      : { reason: " Kiểm thử " };
  await save(fields, invoiceForm);
  const method = mode === "payment" ? mocks.payment : mocks.voidInvoice;
  expect(method).not.toHaveBeenCalled();
  const button = [...container.querySelectorAll<HTMLButtonElement>("dialog button")].find(
    (item) => item.textContent === (confirmed ? "Xác nhận" : "Hủy"),
  );
  expect(button).toBeDefined();
  await act(async () => button?.click());
  expect(method).toHaveBeenCalledTimes(confirmed ? 1 : 0);
  if (confirmed)
    expect(method).toHaveBeenCalledWith(
      "s",
      "i",
      mode === "payment"
        ? { paymentReference: "REF", amountVnd: 0, note: "Ghi chú" }
        : { reason: "Kiểm thử" },
    );
  expect(mocks.workspace).toHaveBeenCalledTimes(confirmed ? 2 : 1);
});
it.each(["PAID", "VOID"] as const)("invoice %s is read only", async (status) => {
  mocks.workspace.mockResolvedValue({
    ...data,
    open: { ...detail, invoices: [{ ...detail.invoices[0], status }] },
  });
  await search();
  await choose();
  expect(container.querySelector('section[aria-label="Hóa đơn"] button')).toBeNull();
});
it.each([409, 422])("invoice error %s reloads only conflicts", async (status) => {
  mocks.payment.mockRejectedValueOnce(
    new ApiError(status, {
      code: status === 409 ? "INVOICE_TRANSITION_INVALID" : "VALIDATION_ERROR",
      detail: "Không thể lưu",
      errors: [{ field: "/paymentReference", code: "INVALID", message: "Kiểm tra mã" }],
    }),
  );
  await search();
  await choose();
  await choose("Ghi nhận đã trả");
  await save({ paymentReference: "REF" }, invoiceForm);
  await choose("Xác nhận");
  expect(mocks.workspace).toHaveBeenCalledTimes(status === 409 ? 2 : 1);
  expect(container.textContent).toContain(
    status === 409 ? "Dữ liệu đã thay đổi, đã tải lại." : "Mã tham chiếu: Kiểm tra mã",
  );
});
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
