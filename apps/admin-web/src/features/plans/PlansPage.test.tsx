// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { PlansPage } from "./PlansPage";
import type { Plan, PlanVersion } from "./api";

const mocks = vi.hoisted(() => ({ plans: vi.fn(), catalog: vi.fn(), plan: vi.fn() }));
vi.mock("./api", () => ({ plansApi: () => ({ ...mocks }) }));
const catalog = {
  features: [{ code: "QUESTION_IMPORT", name: "Nhập câu hỏi" }],
  quotas: [{ code: "CLASSROOMS", name: "Lớp học" }],
};
const version = (number: number, status: PlanVersion["status"]): PlanVersion => ({
  version: number,
  status,
  effectiveFrom: "2026-11-17T03:00:00Z",
  changeNote: `Ghi chú ${number}`,
  createdAt: "2026-11-17T00:00:00Z",
  createdBy: "admin",
  terms: {
    features: number === 1 ? [] : ["QUESTION_IMPORT"],
    quotas: [{ code: "CLASSROOMS", limit: number === 3 ? null : number, unlimited: number === 3 }],
  },
});
const plan: Plan = {
  code: "TEST_A",
  name: "Gói thử",
  audience: "TEACHER",
  currentVersion: 2,
  latestVersion: 3,
  isDefaultFor: ["PERSONAL"],
  versions: [version(3, "SCHEDULED"), version(1, "SUPERSEDED"), version(2, "CURRENT")],
};
let container: HTMLDivElement;
let root: Root;
beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  vi.resetAllMocks();
  mocks.plans.mockResolvedValue([plan]);
  mocks.catalog.mockResolvedValue(catalog);
  mocks.plan.mockResolvedValue(plan);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
const render = async (token = "token") => {
  await act(async () => root.render(<PlansPage token={token} />));
};
async function click(label: string) {
  const button = [...container.querySelectorAll("button")].find(
    (item) => item.textContent === label,
  );
  expect(button).toBeDefined();
  await act(async () => button?.click());
}
it("renders summaries, loads history and compares adjacent versions using catalog labels", async () => {
  await render();
  expect(container.querySelector("table")?.textContent).toContain("Giáo viên23Cá nhân");
  await click("TEST_A");
  expect(mocks.plan).toHaveBeenCalledWith("TEST_A");
  const history = container.querySelector('section[aria-label="Chi tiết gói"]')?.textContent;
  for (const text of [
    "Đã hẹn",
    "Đang áp dụng",
    "Đã thay thế",
    "Nhập câu hỏi: Bật",
    "Lớp học: 1 → 2",
    "Lớp học: 2 → Không giới hạn",
    "10:00",
    "Phiên bản đầu tiên.",
  ])
    expect(history).toContain(text);
});
it("renders loading and empty states", async () => {
  let resolve!: (value: Plan[]) => void;
  mocks.plans.mockReturnValue(
    new Promise<Plan[]>((done) => {
      resolve = done;
    }),
  );
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đang tải");
  await act(async () => resolve([]));
  expect(container.textContent).toContain("Chưa có gói dịch vụ.");
});
it.each([401, 403, 0])("shows API error %s and supports retry", async (status) => {
  mocks.plans.mockRejectedValueOnce(new ApiError(status, { detail: "Không thể xem gói" }));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("Không thể xem gói");
  await click("Thử lại");
  expect(container.querySelector("table")).not.toBeNull();
});
it("supports detail errors and retry without hiding the summary", async () => {
  mocks.plan.mockRejectedValueOnce(new ApiError(404, { detail: "Không tìm thấy gói" }));
  await render();
  await click("TEST_A");
  expect(container.textContent).toContain("Không tìm thấy gói");
  await click("Tải lại chi tiết");
  expect(container.textContent).toContain("Đã hẹn");
});
it("ignores a stale list response after token changes", async () => {
  let resolve!: (value: Plan[]) => void;
  mocks.plans
    .mockReturnValueOnce(
      new Promise<Plan[]>((done) => {
        resolve = done;
      }),
    )
    .mockResolvedValueOnce([]);
  await render();
  await render("new-token");
  await act(async () => resolve([plan]));
  expect(container.textContent).toContain("Chưa có gói dịch vụ.");
  expect(container.querySelector("table")).toBeNull();
});
