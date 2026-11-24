// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { FeatureFlagsPage } from "./FeatureFlagsPage";
import type { ChangePage, FeatureFlagDetail, FeatureFlagSummary } from "./api";

const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  get: vi.fn(),
  create: vi.fn(),
  setRule: vi.fn(),
  changes: vi.fn(),
  evaluate: vi.fn(),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  featureFlagsApi: () => ({ ...mocks }),
}));

const tenant = "22222222-2222-2222-2222-222222222222";
const actor = "11111111-1111-1111-1111-111111111111";
const summaries: FeatureFlagSummary[] = [
  {
    key: "TEST_ON",
    name: "Cờ đang bật",
    description: null,
    revision: 3,
    currentEnvironment: "TEST",
    currentEnvironmentEnabled: true,
    environmentRuleCount: 1,
    tenantRuleCount: 1,
  },
  {
    key: "TEST_OFF",
    name: "Cờ đang tắt",
    description: "Mô tả",
    revision: 1,
    currentEnvironment: "TEST",
    currentEnvironmentEnabled: false,
    environmentRuleCount: 0,
    tenantRuleCount: 0,
  },
];
const detail: FeatureFlagDetail = {
  key: "TEST_ON",
  name: "Cờ đang bật",
  description: null,
  revision: 3,
  currentEnvironment: "TEST",
  rules: [
    {
      environment: "TEST",
      tenantId: null,
      enabled: true,
      updatedBy: actor,
      updatedAt: "2026-11-24T01:00:00Z",
    },
    {
      environment: "TEST",
      tenantId: tenant,
      enabled: false,
      updatedBy: actor,
      updatedAt: "2026-11-24T01:00:00Z",
    },
  ],
  createdBy: actor,
  createdAt: "2026-11-24T00:00:00Z",
};
const history: ChangePage = {
  items: [
    {
      id: "c1",
      actorAccountId: actor,
      changeType: "RULE_SET",
      flagKey: "TEST_ON",
      previousValue: null,
      newValue: { enabled: true },
      environment: "TEST",
      tenantId: null,
      reason: "Mở thử nghiệm nội bộ",
      changedAt: "2026-11-24T01:30:00Z",
    },
  ],
  nextCursor: "next",
  hasMore: true,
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
  mocks.list.mockResolvedValue(summaries);
  mocks.get.mockResolvedValue(detail);
  mocks.changes.mockResolvedValue(history);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

const render = async () => {
  await act(async () => root.render(<FeatureFlagsPage token="token" />));
};
const buttons = (label: string) =>
  [...container.querySelectorAll("button")].filter((item) => item.textContent?.trim() === label);
async function click(label: string) {
  const button = buttons(label)[0];
  expect(button, label).toBeDefined();
  await act(async () => button.click());
}
function type(selector: string, value: string) {
  const element = container.querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
  const setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(element), "value")!.set!;
  setter.call(element, value);
  element.dispatchEvent(new Event("input", { bubbles: true }));
}
async function openDetail() {
  await render();
  await click("TEST_ON");
}
function confirmButton() {
  return buttons("Xác nhận")[0];
}

it("shows loading, then the table with BẬT/TẮT badges and the running environment", async () => {
  let resolve!: (value: FeatureFlagSummary[]) => void;
  mocks.list.mockReturnValue(new Promise((done) => (resolve = done)));
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toContain(
    "Đang tải cờ tính năng…",
  );
  await act(async () => resolve(summaries));
  const table = container.querySelector("table")!.textContent;
  expect(table).toContain("BẬT");
  expect(table).toContain("TẮT");
  expect(table).toContain("1 môi trường1 tenant");
  expect(container.querySelector("ul")?.textContent).toContain("1 môi trường · 1 tenant");
  expect(container.textContent).toContain("Môi trường đang chạy");
});

it("renders the empty state", async () => {
  mocks.list.mockResolvedValue([]);
  await render();
  expect(container.textContent).toContain(
    "Chưa có cờ tính năng nào. Cờ mới luôn ở trạng thái TẮT.",
  );
});

it("shows errors with retry and a dedicated permission-denied message", async () => {
  mocks.list.mockRejectedValueOnce(new ApiError(503, { detail: "Dịch vụ tạm gián đoạn" }));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("Dịch vụ tạm gián đoạn");
  await click("Thử lại");
  expect(container.querySelector("table")).not.toBeNull();
});

it("shows permission denied for 403 without retry or create", async () => {
  mocks.list.mockRejectedValueOnce(new ApiError(403, { detail: "Forbidden" }));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Bạn không có quyền quản lý cờ tính năng.",
  );
  expect(buttons("Thử lại")).toHaveLength(0);
  expect(buttons("Tạo cờ")).toHaveLength(0);
});

it("warns when the environment is not configured", async () => {
  mocks.list.mockResolvedValue(summaries.map((flag) => ({ ...flag, currentEnvironment: null })));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Thiếu cấu hình môi trường — mọi cờ đang ở chế độ an toàn (TẮT)",
  );
});

it("creates a flag, locks while pending and maps a duplicate key", async () => {
  await render();
  await click("Tạo cờ");
  await act(async () => {
    type('[name="key"]', "new_flag");
    type('[name="name"]', "Cờ mới");
    type('[name="reason"]', "Chuẩn bị thử nghiệm");
  });
  expect(container.querySelector<HTMLInputElement>('[name="key"]')!.value).toBe("NEW_FLAG");
  let reject!: (error: ApiError) => void;
  mocks.create.mockReturnValueOnce(new Promise((_resolve, fail) => (reject = fail)));
  const form = container.querySelector("dialog form")!;
  await act(async () =>
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(buttons("Đang tạo…")).toHaveLength(1);
  expect(container.querySelector<HTMLFieldSetElement>("dialog fieldset")!.disabled).toBe(true);
  await act(async () =>
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(mocks.create).toHaveBeenCalledTimes(1);
  expect(mocks.create).toHaveBeenCalledWith({
    key: "NEW_FLAG",
    name: "Cờ mới",
    reason: "Chuẩn bị thử nghiệm",
  });
  await act(async () => reject(new ApiError(409, { code: "FEATURE_FLAG_KEY_TAKEN", detail: "x" })));
  expect(container.textContent).toContain("Mã cờ đã tồn tại.");
  mocks.create.mockResolvedValueOnce({ ...detail, key: "NEW_FLAG", rules: [] });
  await act(async () =>
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(container.textContent).toContain("Đã tạo cờ NEW_FLAG ở trạng thái TẮT.");
  expect(mocks.list).toHaveBeenCalledTimes(2);
});

it("rejects invalid create input client-side", async () => {
  await render();
  await click("Tạo cờ");
  const form = container.querySelector("dialog form")!;
  await act(async () =>
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(mocks.create).not.toHaveBeenCalled();
  expect(container.textContent).toContain("Lý do bắt buộc.");
  expect(container.textContent).toContain("Tên cờ bắt buộc.");
});

it("requires a reason before toggling and sends the expected revision", async () => {
  await openDetail();
  expect(mocks.get).toHaveBeenCalledWith("TEST_ON");
  expect(container.textContent).toContain("Đang chạy");
  const demoOn = container.querySelector<HTMLInputElement>(
    '[role="radiogroup"][aria-label="Trạng thái ở Demo"] input[value="ON"]',
  )!;
  await act(async () => demoOn.click());
  expect(confirmButton().disabled).toBe(true);
  await act(async () => type('dialog dialog [name="reason"]', "   "));
  expect(confirmButton().disabled).toBe(true);
  await act(async () => type('dialog dialog [name="reason"]', "Bật demo cho buổi trình bày"));
  expect(confirmButton().disabled).toBe(false);
  mocks.setRule.mockResolvedValueOnce({ ...detail, revision: 4 });
  await act(async () => confirmButton().click());
  expect(mocks.setRule).toHaveBeenCalledWith("TEST_ON", {
    expectedRevision: 3,
    environment: "DEMO",
    state: "ON",
    reason: "Bật demo cho buổi trình bày",
  });
  expect(container.textContent).toContain("Đã cập nhật quy tắc. Thay đổi có hiệu lực ngay.");
  expect(container.textContent).toContain("Phiên bản 4");
  expect(mocks.list).toHaveBeenCalledTimes(2);
  expect(mocks.changes).toHaveBeenCalledTimes(2);
});

it("warns when turning a flag ON in production", async () => {
  await openDetail();
  const prodOn = container.querySelector<HTMLInputElement>(
    '[role="radiogroup"][aria-label="Trạng thái ở Production"] input[value="ON"]',
  )!;
  await act(async () => prodOn.click());
  expect(container.textContent).toContain("Bạn đang BẬT cờ ở môi trường Production.");
});

it("reloads the detail after a revision conflict", async () => {
  await openDetail();
  await click("Chuyển BẬT");
  await act(async () => type('dialog dialog [name="reason"]', "Mở lại cho tenant"));
  mocks.setRule.mockRejectedValueOnce(
    new ApiError(409, { code: "FEATURE_FLAG_CONFLICT", detail: "x" }),
  );
  await act(async () => confirmButton().click());
  expect(mocks.setRule.mock.calls[0][1]).toMatchObject({
    tenantId: tenant,
    state: "ON",
    expectedRevision: 3,
  });
  expect(container.textContent).toContain(
    "Cờ đã được người khác thay đổi, đã tải lại dữ liệu mới nhất.",
  );
  expect(mocks.get).toHaveBeenCalledTimes(2);
});

it("keeps the reason dialog open with the error for other failures", async () => {
  await openDetail();
  await click("Bỏ quy tắc");
  await act(async () => type('dialog dialog [name="reason"]', "Dọn quy tắc"));
  mocks.setRule.mockRejectedValueOnce(
    new ApiError(422, { code: "FEATURE_FLAG_TENANT_NOT_FOUND", detail: "Không tìm thấy tenant." }),
  );
  await act(async () => confirmButton().click());
  expect(mocks.setRule.mock.calls[0][1]).toMatchObject({ state: "INHERIT" });
  expect(container.textContent).toContain("Không tìm thấy tenant.");
  expect(confirmButton()).toBeDefined();
});

it("validates the tenant UUID before adding a tenant rule", async () => {
  await openDetail();
  await act(async () => type('[name="tenantId"]', "not-a-uuid"));
  await click("Thêm quy tắc tenant");
  expect(container.textContent).toContain("Mã tenant phải là UUID hợp lệ.");
  expect(confirmButton()).toBeUndefined();
});

it("evaluates a tenant and shows the source", async () => {
  await openDetail();
  mocks.evaluate.mockResolvedValueOnce({
    key: "TEST_ON",
    enabled: false,
    source: "TENANT_RULE",
    environment: "TEST",
  });
  await act(async () => type('[name="evaluationTenantId"]', tenant));
  await click("Kiểm tra");
  expect(mocks.evaluate).toHaveBeenCalledWith("TEST_ON", tenant);
  expect(container.textContent).toContain("Theo quy tắc tenant");
});

it("renders history with reason, actor and Vietnam time, and loads more", async () => {
  await openDetail();
  const list = container.querySelector('ol[aria-label="Lịch sử thay đổi"]')!.textContent;
  expect(list).toContain("Mở thử nghiệm nội bộ");
  expect(list).toContain(actor);
  expect(list).toContain("08:30");
  expect(list).toContain("Chưa có quy tắc → BẬT");
  mocks.changes.mockResolvedValueOnce({
    items: [{ ...history.items[0], id: "c2", reason: "Lần trước" }],
    nextCursor: null,
    hasMore: false,
  });
  await click("Tải thêm");
  expect(mocks.changes).toHaveBeenLastCalledWith({ flagKey: "TEST_ON", limit: 10, cursor: "next" });
  expect(container.textContent).toContain("Lần trước");
  expect(buttons("Tải thêm")).toHaveLength(0);
});
