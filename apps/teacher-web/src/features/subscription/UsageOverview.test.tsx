// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { Entitlement } from "./api";
import { UsageOverview } from "./UsageOverview";

const mocks = vi.hoisted(() => ({
  get: vi.fn(),
  session: null as LoginSession | null,
}));
vi.mock("@teachmate/auth/react", async (original) => ({
  ...(await original<typeof import("@teachmate/auth/react")>()),
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({
    activeWorkspace: { workspaceId: "workspace", workspaceName: "Trường THPT Ánh Dương" },
  }),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  getEntitlement: mocks.get,
}));

let container: HTMLDivElement;
let root: Root;

function session(permissions: string[]): LoginSession {
  return {
    accessToken: "token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "owner",
      email: "owner@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "workspace",
          workspaceName: "Trường THPT Ánh Dương",
          workspaceType: "ORGANIZATION",
          roles: ["ORG_OWNER"],
          permissions,
        },
      ],
    },
  };
}

const entitlement: Entitlement = {
  planCode: "SCHOOL_BASIC",
  planName: "Trường học cơ bản",
  version: 2,
  effectiveFrom: "2026-11-01T00:00:00Z",
  source: "DEFAULT_PLAN",
  measuredAt: "2026-11-24T03:00:00Z",
  features: [
    { code: "QUESTION_IMPORT", name: "Nhập câu hỏi từ file Word", granted: true },
    { code: "ASSESSMENT_BLUEPRINT", name: "Sinh đề từ ma trận", granted: false },
  ],
  quotas: [
    {
      code: "CLASSROOMS",
      name: "Lớp đang mở",
      limit: 50,
      unlimited: false,
      used: 50,
      measuredAt: "2026-11-24T03:00:00Z",
      usageStatus: "REACHED",
    },
    {
      code: "TEACHER_SEATS",
      name: "Giáo viên trong không gian làm việc",
      limit: 10,
      unlimited: false,
      used: 8,
      measuredAt: "2026-11-24T03:00:00Z",
      usageStatus: "NEAR_LIMIT",
    },
    {
      code: "ACTIVE_STUDENTS",
      name: "Học sinh hoạt động trong chu kỳ",
      limit: null,
      unlimited: true,
      used: null,
      measuredAt: null,
      usageStatus: "UNMEASURED",
    },
  ],
};

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.session = session(["CLASSROOM_READ", "SUBSCRIPTION_READ"]);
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
      <MemoryRouter>
        <UsageOverview />
      </MemoryRouter>,
    ),
  );
}

it("shows a loading skeleton while the entitlement is in flight", async () => {
  mocks.get.mockReturnValue(new Promise(() => {}));
  await render();
  expect(container.querySelector('[aria-busy="true"]')?.textContent).toContain("Đang tải");
});

it("renders plan, quota badges, unlimited quotas, features and the student note", async () => {
  mocks.get.mockResolvedValue(entitlement);
  await render();
  const text = container.textContent ?? "";
  expect(text).toContain("Trường học cơ bản");
  expect(text).toContain("Gói mặc định");
  expect(text).toContain("Đã đạt giới hạn");
  expect(text).toContain("Sắp hết");
  expect(text).toContain("Không giới hạn");
  expect(text).toContain("Đã bao gồm");
  expect(text).toContain("Chưa có trong gói");
  expect(text).toContain("Học sinh không phải trả phí riêng");
  const bars = container.querySelectorAll('[role="progressbar"]');
  expect(bars).toHaveLength(2);
  expect(bars[0].getAttribute("aria-valuenow")).toBe("50");
  expect(bars[0].getAttribute("aria-valuemax")).toBe("50");
});

it("labels an unmeasured limited quota as not measured", async () => {
  mocks.get.mockResolvedValue({
    ...entitlement,
    quotas: [{ ...entitlement.quotas[2], unlimited: false, limit: 200 }],
  });
  await render();
  expect(container.textContent).toContain("Chưa đo");
  expect(container.textContent).toContain("chưa được áp dụng để chặn");
});

it("shows an empty message when the plan has no quotas", async () => {
  mocks.get.mockResolvedValue({ ...entitlement, quotas: [] });
  await render();
  expect(container.textContent).toContain("chưa cấu hình hạn mức");
});

it("shows the error and retries on demand", async () => {
  mocks.get.mockRejectedValueOnce(new ApiError(503, { detail: "Gói tạm thời không khả dụng." }));
  mocks.get.mockResolvedValueOnce(entitlement);
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Gói tạm thời không khả dụng.",
  );
  const retry = Array.from(container.querySelectorAll("button")).find(
    (button) => button.textContent === "Thử lại",
  );
  await act(async () => retry!.click());
  expect(mocks.get).toHaveBeenCalledTimes(2);
  expect(container.textContent).toContain("Trường học cơ bản");
});

it("shows a permission card without calling the API when SUBSCRIPTION_READ is missing", async () => {
  mocks.session = session(["CLASSROOM_READ"]);
  await render();
  expect(mocks.get).not.toHaveBeenCalled();
  expect(container.textContent).toContain("Bạn không có quyền xem gói và hạn mức");
});

it("maps a server 403 to the permission card", async () => {
  mocks.get.mockRejectedValue(new ApiError(403, { code: "ACCESS_DENIED" }));
  await render();
  expect(container.textContent).toContain("Bạn không có quyền xem gói và hạn mức");
});
