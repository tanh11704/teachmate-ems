// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import type { Classroom } from "./api";
import { TeacherClassrooms } from "./TeacherClassrooms";
import { ClassroomShare } from "./ClassroomShare";
const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  create: vi.fn(),
  update: vi.fn(),
  get: vi.fn(),
  roster: vi.fn(),
  settings: vi.fn(),
  configure: vi.fn(),
  rotate: vi.fn(),
  remove: vi.fn(),
  restore: vi.fn(),
  copy: vi.fn(),
  collaborators: vi.fn(),
  inbox: vi.fn(),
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
  updateClassroom: mocks.update,
  getClassroom: mocks.get,
  listClassroomEnrollments: mocks.roster,
  getJoinSettings: mocks.settings,
  configureJoin: mocks.configure,
  rotateJoinCode: mocks.rotate,
  removeStudent: mocks.remove,
  restoreStudent: mocks.restore,
  listCollaborators: mocks.collaborators,
  listCollaborationInvitations: mocks.inbox,
}));
let container: HTMLDivElement;
let root: Root;
let classroom: Classroom;
beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  Object.defineProperty(navigator, "clipboard", {
    configurable: true,
    value: { writeText: mocks.copy },
  });
  mocks.copy.mockResolvedValue(undefined);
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
          permissions: ["CLASSROOM_READ", "CLASSROOM_MANAGE"],
        },
      ],
    },
  };
  classroom = {
    id: "classroom",
    workspaceId: "workspace",
    name: "Toán 12A",
    subject: "Toán",
    gradeLevel: "12",
    joinCode: "ABCD2345",
    status: "ACTIVE",
    createdAt: "2026-10-18T00:00:00Z",
    updatedAt: "2026-10-18T00:00:00Z",
    capacity: 40,
    activeEnrollmentCount: 1,
    joinCodeExpiresAt: null,
  };
  mocks.list.mockImplementation(async () => [{ ...classroom }]);
  mocks.get.mockImplementation(async () => ({ ...classroom }));
  mocks.roster.mockResolvedValue({
    items: [
      {
        id: "student",
        studentDisplayName: "Minh An",
        studentMaskedEmail: "mi***@example.test",
        studentEmail: null,
        status: "ACTIVE",
        joinedAt: "2026-10-18T00:00:00Z",
      },
      {
        id: "removed",
        studentDisplayName: "Học sinh cũ",
        studentMaskedEmail: "cu***@example.test",
        studentEmail: null,
        status: "REMOVED",
        joinedAt: "2026-10-17T00:00:00Z",
      },
    ],
    page: 0,
    size: 20,
    totalItems: 2,
    totalPages: 1,
    hasNext: false,
  });
  mocks.settings.mockImplementation(async () => ({
    classroomId: classroom.id,
    joinCode: classroom.joinCode,
    capacity: classroom.capacity,
    joinCodeExpiresAt: classroom.joinCodeExpiresAt,
  }));
  mocks.configure.mockImplementation(async (_base, _session, _tenant, _id, policy) => {
    classroom = { ...classroom, ...policy };
    return { classroomId: classroom.id, joinCode: classroom.joinCode, ...policy };
  });
  mocks.remove.mockResolvedValue({});
  mocks.rotate.mockResolvedValue({
    classroomId: classroom.id,
    joinCode: "WXYZ2345",
    capacity: 40,
    joinCodeExpiresAt: null,
  });
  mocks.collaborators.mockResolvedValue({
    owner: { displayName: "Cô Lan", maskedEmail: "la***@example.test" },
    items: [],
  });
  mocks.inbox.mockResolvedValue({
    items: [],
    page: 0,
    size: 20,
    totalItems: 0,
    totalPages: 0,
    hasNext: false,
  });
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});
async function render() {
  await act(async () => root.render(<TeacherClassrooms />));
}
async function click(label: string, scope: ParentNode = container) {
  const button = Array.from(scope.querySelectorAll("button")).find(
    (item) => item.textContent === label,
  );
  expect(button).toBeTruthy();
  await act(async () => button!.click());
}
it("copies code/link without navigating and does not fetch roster for closed cards", async () => {
  await render();
  expect(mocks.roster).not.toHaveBeenCalled();
  expect(container.textContent).toContain("Đang học: 1/40");
  await click("Sao chép mã");
  expect(mocks.copy).toHaveBeenLastCalledWith("ABCD2345");
  await click("Sao chép liên kết");
  expect(mocks.copy.mock.calls[1][0]).toContain("/classrooms?code=ABCD2345");
  expect(container.textContent).toContain("Đã sao chép liên kết");
  expect(container.querySelector('a[href*="?code="]')).toBeNull();
});
it("marks stopped admission on the card and hides share buttons", async () => {
  classroom.joinCodeExpiresAt = "2000-01-01T00:00:00Z";
  await render();
  expect(container.textContent).toContain("Đang dừng nhận");
  expect(container.textContent).not.toContain("Sao chép liên kết");
});
it("marks a full class on the card instead of advertising an open code", async () => {
  classroom.capacity = 1;
  classroom.activeEnrollmentCount = 1;
  await render();
  expect(container.textContent).toContain("Đã đủ sĩ số");
  expect(container.textContent).not.toContain("Đang nhận học sinh");
  expect(container.textContent).not.toContain("Sao chép liên kết");
});
it("opens a wide panel with lazy tabs, a readable roster and collapsed inactive history", async () => {
  await render();
  await click("Chi tiết lớp");
  expect(container.querySelector("dialog")?.open).toBe(true);
  expect(mocks.roster).toHaveBeenCalledOnce();
  expect(mocks.settings).not.toHaveBeenCalled();
  expect(container.querySelector("table")!.querySelectorAll("thead th")).toHaveLength(5);
  expect(container.querySelector("details")?.open).toBe(false);
  expect(container.querySelector('[aria-label="Phân trang học sinh"]')).toBeNull();
  await click("Tham gia lớp");
  expect(mocks.settings).toHaveBeenCalledOnce();
  expect(container.querySelector('[role="tab"][aria-selected="true"]')?.textContent).toBe(
    "Tham gia lớp",
  );
});
it("requires a named, masked-identity confirmation before removal and supports cancellation", async () => {
  await render();
  await click("Chi tiết lớp");
  await click("Gỡ khỏi lớp");
  const confirmation = container.querySelectorAll("dialog")[1];
  expect(confirmation.textContent).toContain("Minh An · mi***@example.test");
  expect(mocks.remove).not.toHaveBeenCalled();
  await act(async () =>
    confirmation.dispatchEvent(new Event("cancel", { cancelable: true, bubbles: true })),
  );
  expect(container.querySelectorAll("dialog")).toHaveLength(1);
  expect(mocks.remove).not.toHaveBeenCalled();
  await click("Gỡ khỏi lớp");
  await click("Gỡ khỏi lớp", container.querySelectorAll("dialog")[1]);
  expect(mocks.remove).toHaveBeenCalledOnce();
  expect(mocks.get).toHaveBeenCalled();
});
it("offers future expiry shortcuts, an input minimum, and a shared rotate confirmation", async () => {
  await render();
  await click("Chi tiết lớp");
  await click("Tham gia lớp");
  await click("Hết hạn sau 7 ngày");
  const input = container.querySelector<HTMLInputElement>('[name="expiry"]')!;
  expect(input.min).not.toBe("");
  expect(new Date(input.value).getTime()).toBeGreaterThan(Date.now() + 6 * 86400000);
  await act(async () =>
    input.form!.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })),
  );
  expect(mocks.configure).toHaveBeenCalledOnce();
  await click("Đổi mã tham gia");
  expect(mocks.rotate).not.toHaveBeenCalled();
  await click("Đổi mã", container.querySelectorAll("dialog")[1]);
  expect(mocks.rotate).toHaveBeenCalledOnce();
});
it("updates admission at the deadline using a timeout, without a polling interval", async () => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date("2026-10-18T00:00:00Z"));
  const interval = vi.spyOn(window, "setInterval");
  classroom.joinCodeExpiresAt = new Date(Date.now() + 2000).toISOString();
  await act(async () => root.render(<ClassroomShare classroom={classroom} />));
  expect(container.textContent).toContain("Sao chép liên kết");
  await act(async () => vi.advanceTimersByTime(2000));
  expect(container.textContent).toContain("Đang dừng nhận");
  expect(container.textContent).not.toContain("Sao chép liên kết");
  expect(interval).not.toHaveBeenCalled();
});

it("filters years including archived and unassigned classes with an empty state", async () => {
  classroom.academicYear = "2026-2027";
  mocks.list.mockResolvedValue([
    { ...classroom },
    { ...classroom, id: "old", name: "Lớp cũ", academicYear: "2025-2026", status: "ARCHIVED" },
    { ...classroom, id: "legacy", name: "Lớp chưa gán", academicYear: null },
  ]);
  await render();
  const select = container.querySelector<HTMLSelectElement>("#year-filter")!;
  expect(container.querySelectorAll("article")).toHaveLength(3);
  async function filter(value: string) {
    await act(async () => {
      select.value = value;
      select.dispatchEvent(new Event("change", { bubbles: true }));
    });
  }
  await filter("2025-2026");
  expect(container.querySelectorAll("article")).toHaveLength(1);
  expect(container.querySelector("article")!.textContent).toContain("Lớp cũ");
  await filter("unassigned");
  expect(container.querySelector("article")!.textContent).toContain("Lớp chưa gán");
  await click("Chi tiết lớp");
  await click("Chỉnh sửa lớp");
  mocks.update.mockResolvedValue({
    ...classroom,
    id: "legacy",
    name: "Lớp chưa gán",
    academicYear: "2026-2027",
  });
  const editYear = container.querySelector<HTMLInputElement>("#edit-year")!;
  editYear.value = "2026-2027";
  await act(async () => {
    editYear.form!.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
  expect(container.textContent).toContain("Không có lớp trong năm học này.");
  await filter("");
  expect(container.querySelectorAll("article")).toHaveLength(3);
});

it("opens the classroom create form on demand and preserves the draft when collapsed", async () => {
  await render();
  const toggle = container.querySelector<HTMLButtonElement>(
    '[aria-controls="create-classroom-panel"]',
  )!;
  const panel = container.querySelector<HTMLElement>("#create-classroom-panel")!;
  expect(panel.hidden).toBe(true);
  expect(toggle.getAttribute("aria-expanded")).toBe("false");
  await act(async () => toggle.click());
  expect(panel.hidden).toBe(false);
  expect(toggle.getAttribute("aria-expanded")).toBe("true");
  container.querySelector<HTMLInputElement>("#class-name")!.value = "Lớp mới";
  await act(async () => toggle.click());
  expect(panel.hidden).toBe(true);
  await act(async () => toggle.click());
  expect(container.querySelector<HTMLInputElement>("#class-name")!.value).toBe("Lớp mới");
});

it("validates and submits the optional year in create and edit forms", async () => {
  classroom.academicYear = "2025-2026";
  mocks.create.mockResolvedValue({ ...classroom, id: "created" });
  mocks.update.mockResolvedValue({ ...classroom, id: "created", academicYear: "2026-2027" });
  await render();
  await act(async () =>
    container.querySelector<HTMLButtonElement>('[aria-controls="create-classroom-panel"]')!.click(),
  );
  const form = container.querySelector<HTMLFormElement>("#create-classroom")!;
  form.querySelector<HTMLInputElement>('[name="name"]')!.value = "Lớp";
  form.querySelector<HTMLInputElement>('[name="subject"]')!.value = "Toán";
  const year = form.querySelector<HTMLInputElement>('[name="academicYear"]')!;
  expect(year.getAttribute("aria-describedby")).toBeTruthy();
  year.value = "2026-2028";
  await act(async () => {
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
  expect(container.textContent).toContain("Năm học phải có dạng YYYY-YYYY gồm hai năm liên tiếp.");
  expect(mocks.create).not.toHaveBeenCalled();
  year.value = "2026-2027";
  await act(async () => {
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
  expect(mocks.create.mock.calls[0][3].academicYear).toBe("2026-2027");
  await click("Chi tiết lớp");
  await click("Chỉnh sửa lớp");
  const editYear = container.querySelector<HTMLInputElement>("#edit-year")!;
  expect(editYear.value).toBe("2025-2026");
  editYear.value = "26-27";
  await act(async () => {
    editYear.form!.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
  expect(container.querySelectorAll("dialog")[1].textContent).toContain("Năm học phải có dạng");
  expect(mocks.update).not.toHaveBeenCalled();
  editYear.value = "2026-2027";
  await act(async () => {
    editYear.form!.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
  expect(mocks.update.mock.calls[0][4].academicYear).toBe("2026-2027");
});

it("navigates all five visible tabs by keyboard and mounts import and collaborators lazily", async () => {
  await render();
  await click("Chi tiết lớp");
  const tabs = [...container.querySelectorAll<HTMLButtonElement>('[role="tab"]')];
  expect(tabs.map((tab) => tab.textContent)).toEqual([
    "Học sinh",
    "Nhóm",
    "Tham gia lớp",
    "Giáo viên",
    "Nhập danh sách",
  ]);
  expect(container.querySelector('[type="file"]')).toBeNull();
  expect(mocks.collaborators).not.toHaveBeenCalled();
  await act(async () =>
    tabs[0].dispatchEvent(new KeyboardEvent("keydown", { key: "End", bubbles: true })),
  );
  expect(tabs[4].getAttribute("aria-selected")).toBe("true");
  expect(document.activeElement).toBe(tabs[4]);
  expect(container.querySelector('[type="file"]')).not.toBeNull();
  await act(async () =>
    tabs[4].dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowRight", bubbles: true })),
  );
  expect(tabs[0].getAttribute("aria-selected")).toBe("true");
  expect(container.querySelector('[type="file"]')).toBeNull();
  await act(async () =>
    tabs[0].dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowLeft", bubbles: true })),
  );
  expect(tabs[4].getAttribute("aria-selected")).toBe("true");
  await act(async () =>
    tabs[4].dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowLeft", bubbles: true })),
  );
  expect(tabs[3].getAttribute("aria-selected")).toBe("true");
  expect(mocks.collaborators).toHaveBeenCalledOnce();
  expect(container.textContent).toContain("Giáo viên cộng tác");
  await act(async () =>
    tabs[3].dispatchEvent(new KeyboardEvent("keydown", { key: "Home", bubbles: true })),
  );
  expect(tabs[0].getAttribute("aria-selected")).toBe("true");
});
it("shows the groups tab to read-only teachers", async () => {
  mocks.session!.user.memberships[0].permissions = ["CLASSROOM_READ"];
  await render();
  await click("Chi tiết lớp");
  expect([...container.querySelectorAll('[role="tab"]')].map((item) => item.textContent)).toEqual([
    "Học sinh",
    "Nhóm",
    "Tham gia lớp",
    "Giáo viên",
  ]);
});
it("hides import for archived classrooms", async () => {
  classroom.status = "ARCHIVED";
  await render();
  await click("Chi tiết lớp");
  expect(
    [...container.querySelectorAll('[role="tab"]')].map((item) => item.textContent),
  ).not.toContain("Nhập danh sách");
});
it("hides import without classroom management permission", async () => {
  mocks.session!.user.memberships[0].permissions = ["CLASSROOM_READ"];
  await render();
  await click("Chi tiết lớp");
  expect(
    [...container.querySelectorAll('[role="tab"]')].map((item) => item.textContent),
  ).not.toContain("Nhập danh sách");
});

it("narrows management controls to the per-class role even with workspace CLASSROOM_MANAGE", async () => {
  mocks.list.mockResolvedValue([
    { ...classroom, myRole: "ASSISTANT", canManage: false, canManageCollaborators: false },
  ]);
  await render();
  expect(container.querySelector("article")!.textContent).toContain("Trợ giảng");
  await click("Chi tiết lớp");
  const dialog = container.querySelector("dialog")!;
  const labels = [...dialog.querySelectorAll("button")].map((item) => item.textContent);
  for (const hidden of ["Chỉnh sửa lớp", "Nhân bản lớp", "Lưu trữ lớp", "Gỡ khỏi lớp"])
    expect(labels).not.toContain(hidden);
  expect([...dialog.querySelectorAll('[role="tab"]')].map((tab) => tab.textContent)).toEqual([
    "Học sinh",
    "Nhóm",
    "Tham gia lớp",
    "Giáo viên",
  ]);
  await click("Tham gia lớp");
  expect(container.textContent).toContain("Bạn chỉ có quyền xem điều kiện tham gia.");
  expect(container.querySelector('[name="expiry"]')).toBeNull();
});

it("lets a co-teacher manage students but not archive, clone or manage collaborators", async () => {
  mocks.list.mockResolvedValue([
    { ...classroom, myRole: "CO_TEACHER", canManage: true, canManageCollaborators: false },
  ]);
  await render();
  await click("Chi tiết lớp");
  const labels = [...container.querySelector("dialog")!.querySelectorAll("button")].map(
    (item) => item.textContent,
  );
  expect(labels).toContain("Chỉnh sửa lớp");
  expect(labels).toContain("Gỡ khỏi lớp");
  expect(labels).not.toContain("Nhân bản lớp");
  expect(labels).not.toContain("Lưu trữ lớp");
  await click("Giáo viên");
  expect(container.textContent).toContain(
    "Chỉ chủ lớp hoặc quản trị tổ chức được mời và thu hồi quyền.",
  );
  expect(container.querySelector("#collaborator-email")).toBeNull();
});
