// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { Appeal, CaseDetail, CaseItem, Page } from "./api";
import { ModerationPage } from "./ModerationPage";

const mocks = vi.hoisted(() => ({
  listCases: vi.fn(),
  caseDetail: vi.fn(),
  decide: vi.fn(),
  listAppeals: vi.fn(),
  resolve: vi.fn(),
}));
vi.mock("./api", () => ({ moderationApi: () => mocks }));

const item: CaseItem = {
  id: "case-1",
  targetType: "ACCOUNT",
  target: { id: "target", displayName: "Tài khoản mẫu", status: "ACTIVE" },
  status: "OPEN",
  reportCount: 1,
  topCategory: "SPAM",
  version: 7,
  openedAt: "2026-12-01T09:00:00Z",
  resolvedAt: null,
};
const page = (items: CaseItem[], nextCursor: string | null = null): Page<CaseItem> => ({
  items,
  nextCursor,
  hasMore: nextCursor !== null,
});
const detail: CaseDetail = {
  ...item,
  reports: [
    { category: "SPAM", description: "<img src=x onerror=alert(1)>", createdAt: item.openedAt },
  ],
  decisions: [],
  appeals: [],
};
let element: HTMLDivElement;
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
  mocks.listCases.mockResolvedValue(page([item]));
  mocks.caseDetail.mockResolvedValue(detail);
  mocks.listAppeals.mockResolvedValue(page([]));
  element = document.createElement("div");
  document.body.append(element);
  root = createRoot(element);
});
afterEach(async () => {
  await act(async () => root.unmount());
  element.remove();
  vi.unstubAllGlobals();
});

function render(mayModerate = true, mayLock = true) {
  return act(async () =>
    root.render(
      <ModerationPage
        token="fixture"
        currentAccountId="admin"
        mayModerate={mayModerate}
        mayLock={mayLock}
      />,
    ),
  );
}

function button(name: string, scope: ParentNode = element) {
  const found = [...scope.querySelectorAll("button")].find(
    (item) => item.textContent?.trim() === name,
  );
  expect(found, name).toBeDefined();
  return found!;
}
const click = (name: string, scope?: ParentNode) =>
  act(async () => {
    button(name, scope).click();
  });

it("shows a skeleton while loading and an empty state for an empty queue", async () => {
  let settle!: (result: Page<CaseItem>) => void;
  mocks.listCases.mockReturnValue(
    new Promise<Page<CaseItem>>((resolve) => {
      settle = resolve;
    }),
  );
  await render();
  expect(element.querySelector('[aria-label="Đang tải"]')).not.toBeNull();
  await act(async () => settle(page([])));
  expect(element.textContent).toContain("Không có báo cáo đang chờ xử lý");
});

it("shows a retryable error and supports a cursor page without treating evidence as HTML", async () => {
  const second = {
    ...item,
    id: "case-2",
    target: { ...item.target, displayName: "Tài khoản thứ hai" },
  };
  mocks.listCases
    .mockRejectedValueOnce(new Error("Network"))
    .mockResolvedValueOnce(page([item], "cursor"))
    .mockResolvedValueOnce(page([second]));
  await render();
  await click("Thử lại");
  expect(element.textContent).toContain(detail.reports[0].description);
  expect(element.querySelector('[src="x"]')).toBeNull();
  await click("Xem thêm");
  expect(mocks.listCases).toHaveBeenLastCalledWith(
    { status: "OPEN", cursor: "cursor" },
    expect.any(AbortSignal),
  );
  expect(element.textContent).toContain("Tài khoản thứ hai");
});

it("protects the queue from a missing permission and handles a server revocation", async () => {
  await render(false);
  expect(mocks.listCases).not.toHaveBeenCalled();
  expect(element.textContent).toContain("Bạn không có quyền");
  mocks.listCases.mockRejectedValueOnce(new ApiError(403, { code: "MODERATION_ACCESS_DENIED" }));
  await render();
  expect(element.querySelector('[role="alert"]')?.textContent).toContain("Bạn không có quyền");
});

it("hides LOCK without SYSTEM_MANAGE and activates the appeals tab by keyboard", async () => {
  await render(true, false);
  expect(element.textContent).not.toContain("Khóa tài khoản");
  const tab = button("Đang mở");
  await act(async () =>
    tab.dispatchEvent(new KeyboardEvent("keydown", { key: "End", bubbles: true })),
  );
  expect(button("Khiếu nại").getAttribute("aria-selected")).toBe("true");
  expect(element.textContent).toContain("Không có khiếu nại đang chờ xử lý");
});

it("opens the case evidence directly from an appeal without offering a second case decision", async () => {
  const appeal: Appeal = {
    id: "appeal-1",
    caseId: "case-2",
    decisionId: "decision-1",
    target: item.target,
    action: "WARN",
    statement: "Tôi muốn hồ sơ được xem xét lại.",
    status: "OPEN",
    resolver: null,
    resolutionReason: null,
    createdAt: item.openedAt,
    resolvedAt: null,
  };
  mocks.listAppeals.mockResolvedValue({ items: [appeal], nextCursor: null, hasMore: false });
  await render();
  await click("Khiếu nại");
  await click("Xem hồ sơ gốc");
  expect(mocks.caseDetail).toHaveBeenLastCalledWith("case-2", expect.any(AbortSignal));
  expect(element.textContent).toContain(detail.reports[0].description);
  expect(element.textContent).not.toContain("Ra quyết định");
  await click("Đóng hồ sơ gốc");
  expect(element.textContent).not.toContain(detail.reports[0].description);
});

it("requires a reason, disables confirmation while saving and reloads after a version conflict", async () => {
  await render();
  await click("Khóa tài khoản");
  const dialog = element.querySelector("dialog")!;
  await click("Khóa tài khoản", dialog);
  expect(dialog.textContent).toContain("Nhập lý do");
  expect(mocks.decide).not.toHaveBeenCalled();
  const textarea = dialog.querySelector("textarea")!;
  await act(async () => {
    Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, "value")!.set!.call(
      textarea,
      "Lý do mẫu",
    );
    textarea.dispatchEvent(new Event("input", { bubbles: true }));
  });
  let reject!: (reason: unknown) => void;
  mocks.decide.mockReturnValue(
    new Promise((_, fail) => {
      reject = fail;
    }),
  );
  await click("Khóa tài khoản", dialog);
  expect(button("Đang xử lý…", dialog).disabled).toBe(true);
  expect(mocks.decide).toHaveBeenCalledWith("case-1", "LOCK", "Lý do mẫu", 7);
  await act(async () => reject(new ApiError(409, { code: "MODERATION_STATE_CONFLICT" })));
  expect(element.querySelector("dialog")).toBeNull();
  expect(element.textContent).toContain("Hồ sơ vừa thay đổi");
  expect(mocks.caseDetail).toHaveBeenCalledTimes(2);
});
