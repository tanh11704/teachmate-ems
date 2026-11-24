// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { PlansPage } from "./PlansPage";
import type { Plan, PlanVersion } from "./api";

const mocks = vi.hoisted(() => ({
  plans: vi.fn(),
  catalog: vi.fn(),
  plan: vi.fn(),
  create: vi.fn(),
  schedule: vi.fn(),
  assignDefault: vi.fn(),
}));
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

function field(name: string) {
  return container.querySelector<HTMLInputElement | HTMLTextAreaElement>(`[name="${name}"]`)!;
}
async function submit() {
  await act(async () => {
    container
      .querySelector("form")!
      .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
}
it("validates create fields, toggles unlimited and maps backend field errors", async () => {
  await render();
  await click("Tạo gói");
  field("CLASSROOMS").value = "-1";
  await submit();
  expect(mocks.create).not.toHaveBeenCalled();
  expect(container.textContent).toContain("Ghi chú bắt buộc");
  expect(container.textContent).toContain("Nhập số nguyên");
  field("code").value = "TEST_NEW";
  field("name").value = "Gói mới";
  field("changeNote").value = "Thử tạo gói";
  const unlimited = [
    ...container.querySelectorAll<HTMLInputElement>('input[type="checkbox"]'),
  ].find((input) => input.parentElement?.textContent?.includes("Không giới hạn"))!;
  await act(async () => unlimited.click());
  expect(field("CLASSROOMS").disabled).toBe(true);
  mocks.create.mockRejectedValueOnce(
    new ApiError(422, {
      detail: "Dữ liệu chưa hợp lệ",
      errors: [{ field: "/name", code: "INVALID", message: "Tên cần thay đổi" }],
    }),
  );
  await submit();
  expect(field("name").getAttribute("aria-invalid")).toBe("true");
  expect(container.textContent).toContain("Tên cần thay đổi");
  expect(mocks.create.mock.calls[0][0]).toMatchObject({
    code: "TEST_NEW",
    terms: { quotas: [{ code: "CLASSROOMS", limit: null, unlimited: true }] },
  });
  expect(mocks.create.mock.calls[0][0]).not.toHaveProperty("effectiveFrom");
  await submit();
  expect(container.textContent).toContain("Đã tạo gói dịch vụ.");
});
it("converts a scheduled Vietnam time to UTC regardless of browser timezone", async () => {
  await render();
  await click("Tạo gói");
  field("code").value = "TEST_TIME";
  field("name").value = "Gói hẹn";
  field("changeNote").value = "Hẹn áp dụng";
  const immediate = [
    ...container.querySelectorAll<HTMLInputElement>('input[type="checkbox"]'),
  ].find((input) => input.parentElement?.textContent?.includes("Áp dụng ngay"))!;
  await act(async () => immediate.click());
  field("effectiveFrom").value = "2099-01-02T10:30";
  await submit();
  expect(mocks.create.mock.calls[0][0].effectiveFrom).toBe("2099-01-02T03:30:00.000Z");
});
it("prefills latest terms, prevents duplicate submission and reloads after Q6 conflict", async () => {
  await render();
  await click("TEST_A");
  await click("Tạo phiên bản mới");
  expect(field("CLASSROOMS").disabled).toBe(true);
  expect(container.querySelector<HTMLInputElement>('[name="features"]')?.checked).toBe(true);
  field("changeNote").value = "Đổi phiên bản";
  let reject!: (error: ApiError) => void;
  mocks.schedule.mockReturnValueOnce(
    new Promise((_resolve, fail) => {
      reject = fail;
    }),
  );
  await submit();
  expect(container.querySelector<HTMLFieldSetElement>("form fieldset")?.disabled).toBe(true);
  await submit();
  expect(mocks.schedule).toHaveBeenCalledTimes(1);
  expect(mocks.schedule.mock.calls[0]).toEqual([
    "TEST_A",
    { expectedLatestVersion: 3, changeNote: "Đổi phiên bản", terms: plan.versions[0].terms },
  ]);
  await act(async () => reject(new ApiError(409, { code: "PLAN_VERSION_CONFLICT" })));
  expect(container.textContent).toContain("Gói vừa được cập nhật, tải lại để xem phiên bản mới");
  expect(mocks.plan).toHaveBeenCalledTimes(2);
  await click("Tạo phiên bản mới");
  field("changeNote").value = "Thử lại";
  await submit();
  expect(mocks.schedule).toHaveBeenCalledTimes(2);
});
it("filters defaults by audience and assigns only the selected workspace kind", async () => {
  mocks.plans.mockResolvedValue([
    plan,
    {
      ...plan,
      code: "TEST_ORG",
      name: "Trung tâm",
      audience: "CENTER",
      isDefaultFor: ["ORGANIZATION"],
    },
    { ...plan, code: "TEST_ENT", name: "Doanh nghiệp", audience: "ENTERPRISE", isDefaultFor: [] },
  ]);
  await render();
  const [personal, organization] = container.querySelectorAll<HTMLSelectElement>("select");
  expect([...personal.options].map((option) => option.value)).toEqual(["", "TEST_A"]);
  expect([...organization.options].map((option) => option.value)).toEqual([
    "",
    "TEST_ORG",
    "TEST_ENT",
  ]);
  await act(async () => {
    organization.value = "TEST_ENT";
    organization.dispatchEvent(new Event("change", { bubbles: true }));
  });
  expect(mocks.assignDefault).toHaveBeenCalledWith("ORGANIZATION", "TEST_ENT");
  expect(container.textContent).toContain("Đã cập nhật gói mặc định.");
});
