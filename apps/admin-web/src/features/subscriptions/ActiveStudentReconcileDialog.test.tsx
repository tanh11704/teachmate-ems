// @vitest-environment jsdom
import { ApiError } from "@teachmate/api-client";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ActiveStudentPanel } from "./ActiveStudentPanel";
import { subscriptionsApi, type ActiveStudentMonth, type ActiveStudentReconciliation } from "./api";

const month: ActiveStudentMonth = {
  cycle: "2026-11",
  status: "MISSING",
  revision: null,
  ruleVersion: null,
  studentCount: 1,
  computedAt: "2026-12-01T00:00:00Z",
};
const saved: ActiveStudentMonth = { ...month, status: "CLOSED", revision: 1, ruleVersion: 1 };
const preview: ActiveStudentReconciliation = {
  cycle: month.cycle,
  latestRevision: 0,
  recordedCount: null,
  recomputedCount: 1,
  added: [{ studentId: "00000000-0000-4000-8000-000000000001", displayName: null }],
  removed: [],
};
type Api = ReturnType<typeof subscriptionsApi>;
const months = vi.fn<Api["activeStudentMonths"]>();
const students = vi.fn<Api["activeStudents"]>();
const reconcile = vi.fn<Api["reconcileActiveStudents"]>();
const revise = vi.fn<Api["reviseActiveStudents"]>();
const api = {
  ...subscriptionsApi("token"),
  activeStudentMonths: months,
  activeStudents: students,
  reconcileActiveStudents: reconcile,
  reviseActiveStudents: revise,
};
let root: Root;
let container: HTMLDivElement;

beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  months
    .mockReset()
    .mockResolvedValue({ items: [month, { ...month, cycle: "2026-12", status: "PROVISIONAL" }] });
  students.mockReset();
  reconcile.mockReset().mockResolvedValue(preview);
  revise.mockReset().mockResolvedValue(saved);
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
  await act(async () => root.render(<ActiveStudentPanel api={api} workspaceId="w" />));
}

function button(label: string) {
  const match = [...container.querySelectorAll("button")].find(
    (item) => (item.getAttribute("aria-label") ?? item.textContent) === label,
  );
  if (!match) throw new Error(`Missing button: ${label}`);
  return match;
}

async function open() {
  await render();
  await act(async () => button("Đối soát tháng 2026-11").click());
}

async function reason(text: string) {
  const input = container.querySelector("textarea");
  if (!input) throw new Error("Missing reason input");
  await act(async () => {
    Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, "value")?.set?.call(input, text);
    input.dispatchEvent(new Event("input", { bubbles: true }));
  });
}

it("previews a missing month, trims the reason, and reloads the panel after revision 1", async () => {
  await open();
  expect(container.querySelector('[aria-label="Đối soát tháng 2026-12"]')).toBeNull();
  expect(reconcile).toHaveBeenCalledWith("w", month.cycle);
  expect(container.querySelector("dialog")?.textContent).toContain("Số đã chốt: —");
  expect(container.querySelector("dialog")?.textContent).toContain("Số tính lại: 1");
  expect(container.querySelector("dialog")?.textContent).toContain(
    "Tài khoản không hoạt động (00000000…)",
  );
  expect(button("Xác nhận đối soát").disabled).toBe(true);
  await reason("   ");
  await act(async () => button("Xác nhận đối soát").click());
  expect(revise).not.toHaveBeenCalled();
  await reason("  Kiểm tra  ");
  expect(container.textContent).toContain("12/500 ký tự");
  months.mockResolvedValueOnce({ items: [saved] });
  await act(async () => button("Xác nhận đối soát").click());
  expect(revise).toHaveBeenCalledWith("w", month.cycle, {
    expectedRevision: 0,
    reason: "Kiểm tra",
  });
  expect(months).toHaveBeenCalledTimes(2);
  expect(container.querySelector("dialog")).toBeNull();
  expect(container.querySelector("tbody tr")?.textContent).toContain("Đã chốt");
});

it("shows the 422 no-change message as an informational status", async () => {
  revise.mockRejectedValueOnce(
    new ApiError(422, { detail: "Số liệu không thay đổi so với bản đã chốt." }),
  );
  await open();
  await reason("Kiểm tra");
  await act(async () => button("Xác nhận đối soát").click());
  expect(container.querySelector('dialog [role="status"]')?.textContent).toContain(
    "Số liệu không thay đổi",
  );
  expect(container.querySelector('dialog [role="alert"]')).toBeNull();
  expect(months).toHaveBeenCalledTimes(1);
});

it("reloads the preview on 409 and uses its revision on the next confirmation", async () => {
  revise.mockRejectedValueOnce(new ApiError(409, { code: "ACTIVE_STUDENT_SNAPSHOT_CONFLICT" }));
  reconcile
    .mockResolvedValueOnce(preview)
    .mockResolvedValueOnce({ ...preview, latestRevision: 3, recordedCount: 2 });
  await open();
  await reason("Kiểm tra");
  await act(async () => button("Xác nhận đối soát").click());
  expect(reconcile).toHaveBeenCalledTimes(2);
  expect(revise).toHaveBeenCalledTimes(1);
  expect(container.querySelector('dialog [role="status"]')?.textContent).toContain(
    "Bản chốt vừa thay đổi",
  );
  expect(container.querySelector("dialog")?.textContent).toContain("Số đã chốt: 2");
  await act(async () => button("Xác nhận đối soát").click());
  expect(revise).toHaveBeenLastCalledWith("w", month.cycle, {
    expectedRevision: 3,
    reason: "Kiểm tra",
  });
});

it("retries month and student requests and shows the student total", async () => {
  months.mockRejectedValueOnce(new Error());
  students.mockRejectedValueOnce(new Error()).mockResolvedValueOnce({
    cycle: month.cycle,
    status: "MISSING",
    page: 0,
    size: 50,
    total: 1,
    items: preview.added,
  });
  await render();
  await act(async () => button("Thử lại").click());
  expect(months).toHaveBeenCalledTimes(2);
  await act(async () => button(month.cycle).click());
  await act(async () => button("Thử lại").click());
  expect(students).toHaveBeenCalledTimes(2);
  expect(container.textContent).toContain("Tổng 1 học sinh");
});
