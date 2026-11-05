// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { RosterImport } from "./RosterImport";
import type { RosterImportPreview, RosterImportReport } from "./api";
import type { LoginSession } from "@teachmate/auth";
const mocks = vi.hoisted(() => ({ preview: vi.fn(), commit: vi.fn(), changed: vi.fn() }));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  previewRosterImport: mocks.preview,
  importRoster: mocks.commit,
}));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const preview: RosterImportPreview = {
  fileName: "roster.csv",
  headers: ["email", "contact"],
  emailColumn: "email",
  totalRows: 2,
  rows: [
    {
      rowNumber: 1,
      email: "student@example.test",
      maskedEmail: "st***@example.test",
      studentDisplayName: "An",
      outcome: "INVITE",
      reasonCode: "INVITATION_READY",
      reason: "Sẽ tạo lời mời.",
    },
    {
      rowNumber: 2,
      email: "bad-email",
      maskedEmail: null,
      studentDisplayName: null,
      outcome: "FAIL",
      reasonCode: "EMAIL_INVALID",
      reason: "Địa chỉ email không hợp lệ.",
    },
  ],
  summary: { create: 1, skip: 0, fail: 1 },
};
const report: RosterImportReport = {
  created: 1,
  skipped: 0,
  failed: 0,
  rows: [
    {
      rowNumber: 1,
      maskedEmail: "st***@example.test",
      outcome: "INVITED",
      reasonCode: "INVITATION_CREATED",
      reason: "Đã tạo lời mời.",
    },
  ],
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
  mocks.preview.mockResolvedValue(preview);
  mocks.commit.mockResolvedValue(report);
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
      <RosterImport
        session={session}
        tenantId="workspace"
        classroomId="classroom"
        onChanged={mocks.changed}
      />,
    ),
  );
}
function button(text: string) {
  return [...container.querySelectorAll("button")].find(
    (item) => item.textContent?.trim() === text,
  )!;
}
async function click(text: string) {
  await act(async () => button(text).click());
}
async function choose(name = "roster.csv") {
  await act(async () => {
    const input = container.querySelector<HTMLInputElement>('[type="file"]')!;
    Object.defineProperty(input, "files", {
      configurable: true,
      value: [new File(["email\nstudent@example.test"], name, { type: "text/csv" })],
    });
    input.dispatchEvent(new Event("change", { bubbles: true }));
  });
}
it("requires a file, shows pending preview and preserves failed rows in the final report", async () => {
  await render();
  expect(button("Xem trước").disabled).toBe(true);
  await choose();
  let resolve!: (value: RosterImportPreview) => void;
  mocks.preview.mockReturnValueOnce(
    new Promise<RosterImportPreview>((done) => {
      resolve = done;
    }),
  );
  await click("Xem trước");
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đang đọc tệp");
  await act(async () => resolve(preview));
  expect(container.textContent).toContain("Địa chỉ email không hợp lệ.");
  expect(container.textContent).not.toContain("student@example.test");
  await click("Xác nhận nhập");
  expect(container.querySelector("dialog")?.textContent).toContain("Tạo 1 lời mời vào lớp?");
  await click("Tạo lời mời");
  expect(mocks.commit).toHaveBeenCalledOnce();
  expect(mocks.commit.mock.calls[0][4]).toEqual([{ rowNumber: 1, email: "student@example.test" }]);
  expect(container.querySelector('[aria-live="polite"]')?.textContent).toContain(
    "Lời mời đã tạo 1 · Bỏ qua 0 · Lỗi 1",
  );
  expect(mocks.changed).toHaveBeenCalledOnce();
});
it("reruns preview for the selected email mapping", async () => {
  await render();
  await choose();
  await click("Xem trước");
  await act(async () => {
    const select = container.querySelector("select")!;
    select.value = "contact";
    select.dispatchEvent(new Event("change", { bubbles: true }));
  });
  expect(mocks.preview).toHaveBeenCalledTimes(2);
  expect(mocks.preview.mock.calls[1][5]).toBe("contact");
});
it("guards double submission until the request completes", async () => {
  await render();
  await choose();
  await click("Xem trước");
  await click("Xác nhận nhập");
  let resolve!: (value: RosterImportReport) => void;
  mocks.commit.mockReturnValueOnce(
    new Promise<RosterImportReport>((done) => {
      resolve = done;
    }),
  );
  await act(async () => {
    button("Tạo lời mời").click();
    button("Tạo lời mời").click();
  });
  expect(mocks.commit).toHaveBeenCalledOnce();
  await act(async () => resolve(report));
});
it("shows API errors and rejects unsupported files before upload", async () => {
  await render();
  await choose("roster.png");
  await click("Xem trước");
  expect(mocks.preview).not.toHaveBeenCalled();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("CSV UTF-8");
  await choose();
  mocks.preview.mockRejectedValueOnce(new Error("Bạn không có quyền quản lý lớp."));
  await click("Xem trước");
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Bạn không có quyền quản lý lớp.",
  );
});
it("aborts an outstanding preview on unmount", async () => {
  await render();
  await choose();
  mocks.preview.mockReturnValueOnce(new Promise(() => {}));
  await click("Xem trước");
  const signal = mocks.preview.mock.calls[0][6] as AbortSignal;
  await act(async () => root.render(null));
  expect(signal.aborted).toBe(true);
});
