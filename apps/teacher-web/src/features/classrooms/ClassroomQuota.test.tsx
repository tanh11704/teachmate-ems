// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { EntitlementQuota } from "../subscription/api";
import { TeacherClassrooms } from "./TeacherClassrooms";

const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  create: vi.fn(),
  entitlement: vi.fn(),
  session: null as LoginSession | null,
}));
vi.mock("@teachmate/auth/react", async (original) => ({
  ...(await original<typeof import("@teachmate/auth/react")>()),
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({
    activeWorkspace: { workspaceId: "workspace", workspaceName: "Lớp của tôi" },
  }),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  listClassrooms: mocks.list,
  createClassroom: mocks.create,
  listCollaborationInvitations: () =>
    Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0, hasNext: false }),
}));
vi.mock("../subscription/api", async (original) => ({
  ...(await original<typeof import("../subscription/api")>()),
  getEntitlement: mocks.entitlement,
}));

let container: HTMLDivElement;
let root: Root;

function quota(used: number, usageStatus: EntitlementQuota["usageStatus"]): EntitlementQuota {
  return {
    code: "CLASSROOMS",
    name: "Lớp đang mở",
    limit: 50,
    unlimited: false,
    used,
    measuredAt: "2026-11-24T03:00:00Z",
    usageStatus,
  };
}
function entitlementWith(classrooms: EntitlementQuota) {
  return {
    planCode: "TEACHER_FREE",
    planName: "Giáo viên miễn phí",
    version: 1,
    effectiveFrom: "2026-11-01T00:00:00Z",
    source: "DEFAULT_PLAN",
    features: [],
    quotas: [classrooms],
  };
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.session = {
    accessToken: "test",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "teacher",
      email: "teacher@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "workspace",
          workspaceName: "Cá nhân",
          workspaceType: "PERSONAL",
          roles: ["TEACHER"],
          permissions: ["CLASSROOM_READ", "CLASSROOM_MANAGE", "SUBSCRIPTION_READ"],
        },
      ],
    },
  };
  mocks.list.mockResolvedValue([]);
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
        <TeacherClassrooms />
      </MemoryRouter>,
    ),
  );
}
function openButton() {
  return Array.from(container.querySelectorAll("button")).find(
    (button) => button.textContent === "Tạo lớp mới",
  )!;
}

it("warns near the limit without blocking creation", async () => {
  mocks.entitlement.mockResolvedValue(entitlementWith(quota(45, "NEAR_LIMIT")));
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toContain(
    "Bạn đã dùng 45/50 lớp đang mở",
  );
  expect(openButton().disabled).toBe(false);
});

it("disables create with an explanation when the classroom quota is reached", async () => {
  mocks.entitlement.mockResolvedValue(entitlementWith(quota(50, "REACHED")));
  await render();
  const button = openButton();
  expect(button.disabled).toBe(true);
  const describedBy = button.getAttribute("aria-describedby");
  expect(describedBy).toBe("classroom-quota-notice");
  const notice = container.querySelector(`#${describedBy}`);
  expect(notice?.getAttribute("role")).toBe("alert");
  expect(notice?.textContent).toContain("50/50 lớp đang mở");
  expect(notice?.querySelector('a[href="/usage"]')).toBeTruthy();
});

it("shows the server message on 409 PLAN_QUOTA_REACHED and refreshes usage", async () => {
  mocks.entitlement.mockResolvedValue(entitlementWith(quota(49, "NEAR_LIMIT")));
  mocks.create.mockRejectedValue(
    new ApiError(409, {
      code: "PLAN_QUOTA_REACHED",
      detail: "Không gian làm việc đã dùng 50/50 lớp đang mở theo gói Giáo viên miễn phí.",
    }),
  );
  await render();
  await act(async () => openButton().click());
  const form = container.querySelector<HTMLFormElement>("#create-classroom")!;
  (form.querySelector("#class-name") as HTMLInputElement).value = "Toán 10A";
  (form.querySelector("#class-subject") as HTMLInputElement).value = "Toán";
  await act(async () => form.requestSubmit());
  expect(container.textContent).toContain("đã dùng 50/50 lớp đang mở");
  expect(mocks.entitlement).toHaveBeenCalledTimes(2);
});

it("never calls the entitlement API without SUBSCRIPTION_READ", async () => {
  mocks.session!.user.memberships[0].permissions = ["CLASSROOM_READ", "CLASSROOM_MANAGE"];
  await render();
  expect(mocks.entitlement).not.toHaveBeenCalled();
  expect(openButton().disabled).toBe(false);
});
