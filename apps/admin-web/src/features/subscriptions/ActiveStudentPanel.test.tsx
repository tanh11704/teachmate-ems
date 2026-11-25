// @vitest-environment jsdom
import { ApiError } from "@teachmate/api-client";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ActiveStudentPanel } from "./ActiveStudentPanel";
import { subscriptionsApi, type ActiveStudentMonth, type ActiveStudentPage } from "./api";

const computedAt = "2026-11-30T18:00:00Z";
const items: ActiveStudentMonth[] = [
  { cycle: "2026-10", status: "CLOSED", studentCount: 2, revision: 1, ruleVersion: 1, computedAt },
  {
    cycle: "2026-11",
    status: "MISSING",
    studentCount: 1,
    revision: null,
    ruleVersion: null,
    computedAt,
  },
  {
    cycle: "2026-12",
    status: "PROVISIONAL",
    studentCount: 1,
    revision: null,
    ruleVersion: null,
    computedAt,
  },
];
const page: ActiveStudentPage = {
  cycle: "2026-10",
  status: "CLOSED",
  page: 0,
  size: 1,
  total: 2,
  items: [{ studentId: "00000001-0000-4000-8000-000000000001", displayName: "Học sinh mẫu" }],
};
const months = vi.fn<ReturnType<typeof subscriptionsApi>["activeStudentMonths"]>();
const students = vi.fn<ReturnType<typeof subscriptionsApi>["activeStudents"]>();
const api = { ...subscriptionsApi("token"), activeStudentMonths: months, activeStudents: students };
let container: HTMLDivElement;
let root: Root;

beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  months.mockReset().mockResolvedValue({ items });
  students.mockReset();
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

async function render(workspaceId = "w") {
  await act(async () =>
    root.render(<ActiveStudentPanel key={workspaceId} workspaceId={workspaceId} api={api} />),
  );
}

function button(text: string) {
  const control = [...container.querySelectorAll("button")].find(
    (item) => item.textContent === text,
  );
  if (!control) throw new Error(`Missing button: ${text}`);
  return control;
}

it("loads six months ending in the current Vietnam month and renders the three statuses", async () => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date(computedAt));
  await render();
  expect(months).toHaveBeenCalledWith("w", "2026-07", "2026-12");
  expect(
    [...container.querySelectorAll("tbody tr")].map((row) => row.children[1].textContent),
  ).toEqual(["Đã chốt", "Chưa chốt", "Tạm tính"]);
  expect(container.querySelector("tbody tr:nth-child(2) td:nth-last-child(2)")?.textContent).toBe(
    "—",
  );
});

it("opens the list, pages by total, and labels an inactive account", async () => {
  students.mockImplementation(async (_workspace, _cycle, index) =>
    index === 0
      ? page
      : {
          ...page,
          page: 1,
          items: [{ studentId: "12345678-0000-4000-8000-000000000002", displayName: null }],
        },
  );
  await render();
  await act(async () => button("2026-10").click());
  expect(students).toHaveBeenLastCalledWith("w", "2026-10", 0);
  expect(container.textContent).toContain("Học sinh mẫu");
  expect(button("Trước").disabled).toBe(true);
  await act(async () => button("Sau").click());
  expect(students).toHaveBeenLastCalledWith("w", "2026-10", 1);
  expect(container.textContent).toContain("Tài khoản không hoạt động (12345678…)");
  expect(container.textContent).not.toContain("Học sinh mẫu");
  expect(button("Sau").disabled).toBe(true);
  await act(async () => button("Trước").click());
  expect(students).toHaveBeenLastCalledWith("w", "2026-10", 0);
});

it("shows API failures for the months and students requests", async () => {
  const error = new ApiError(403, { detail: "Không có quyền" });
  months.mockRejectedValueOnce(error);
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toBe("Không có quyền");
  students.mockRejectedValueOnce(error);
  await render("other");
  await act(async () => button("2026-10").click());
  expect(container.querySelector('[role="alert"]')?.textContent).toBe("Không có quyền");
});

it("ignores a late response after switching workspaces", async () => {
  let finish: ((response: { items: ActiveStudentMonth[] }) => void) | undefined;
  months.mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        finish = resolve;
      }),
  );
  months.mockResolvedValueOnce({ items: [] });
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đang tải");
  await render("other");
  await act(async () => finish?.({ items }));
  expect(container.querySelector('[role="status"]')?.textContent).toBe(
    "Chưa có dữ liệu theo tháng.",
  );
  expect(container.querySelector("table")).toBeNull();
});
