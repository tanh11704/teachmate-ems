// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { Classroom, StudentGroup, StudentGroupSummary } from "./api";
import { StudentGroups } from "./StudentGroups";

const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  get: vi.fn(),
  create: vi.fn(),
  rename: vi.fn(),
  add: vi.fn(),
  remove: vi.fn(),
  roster: vi.fn(),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  listStudentGroups: mocks.list,
  getStudentGroup: mocks.get,
  createStudentGroup: mocks.create,
  renameStudentGroup: mocks.rename,
  addStudentGroupMembers: mocks.add,
  removeStudentGroupMember: mocks.remove,
  listClassroomEnrollments: mocks.roster,
}));

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
let classroom: Classroom;
const summary: StudentGroupSummary = {
  id: "group-1",
  classroomId: "classroom",
  name: "Nhóm 1",
  memberCount: 1,
  createdAt: "2026-11-26T01:00:00Z",
  updatedAt: "2026-11-26T01:00:00Z",
};
const detail: StudentGroup = {
  ...summary,
  members: [
    {
      enrollmentId: "enrollment-an",
      studentId: "student-an",
      studentDisplayName: "Minh An",
      studentMaskedEmail: "mi***@example.test",
      studentEmail: null,
      enrollmentStatus: "ACTIVE",
      addedAt: "2026-11-26T01:00:00Z",
    },
    {
      enrollmentId: "enrollment-old",
      studentId: "student-old",
      studentDisplayName: "Học sinh cũ",
      studentMaskedEmail: "cu***@example.test",
      studentEmail: null,
      enrollmentStatus: "REMOVED",
      addedAt: "2026-11-25T01:00:00Z",
    },
  ],
};
const roster = {
  items: [
    student("enrollment-an", "Minh An", "ACTIVE"),
    student("enrollment-binh", "Thanh Bình", "ACTIVE"),
    student("enrollment-chi", "Lan Chi", "ACTIVE"),
    student("enrollment-old", "Học sinh cũ", "REMOVED"),
  ],
  page: 0,
  size: 100,
  totalItems: 4,
  totalPages: 1,
  hasNext: false,
};
function student(id: string, name: string, status: "ACTIVE" | "REMOVED") {
  return {
    id,
    studentDisplayName: name,
    studentMaskedEmail: `${id.slice(11, 13)}***@example.test`,
    studentEmail: null,
    status,
    joinedAt: "2026-11-20T00:00:00Z",
  };
}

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
  };
  mocks.list.mockResolvedValue([summary]);
  mocks.get.mockResolvedValue(detail);
  mocks.roster.mockResolvedValue(roster);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

async function render(canManage = true) {
  await act(async () =>
    root.render(
      <StudentGroups
        session={session}
        tenantId="workspace"
        classroom={classroom}
        canManage={canManage}
      />,
    ),
  );
}
function button(label: string) {
  return Array.from(container.querySelectorAll("button")).find(
    (item) => item.textContent?.trim() === label,
  );
}
async function click(label: string) {
  const target = button(label);
  expect(target, label).toBeTruthy();
  await act(async () => target!.click());
}
async function type(input: HTMLInputElement, value: string) {
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!;
  await act(async () => {
    setter.call(input, value);
    input.dispatchEvent(new Event("input", { bubbles: true }));
  });
}
async function submitCreate(value: string) {
  await type(container.querySelector<HTMLInputElement>("#group-name")!, value);
  await act(async () =>
    container.querySelector("form")!.dispatchEvent(new Event("submit", { bubbles: true })),
  );
}

it("shows the empty state and creates a group with the trimmed NFC name", async () => {
  mocks.list.mockResolvedValueOnce([]).mockResolvedValueOnce([{ ...summary, memberCount: 0 }]);
  mocks.create.mockResolvedValue({ ...summary, memberCount: 0, members: [] });
  await render();
  expect(container.textContent).toContain("Lớp chưa có nhóm nào");
  expect(container.textContent).toContain(
    "Tạo nhóm để chia học sinh và giao bài riêng cho từng nhóm.",
  );
  await submitCreate("  Nhóm 1  ");
  expect(mocks.create).toHaveBeenCalledTimes(1);
  expect(mocks.create.mock.calls[0].slice(1, 5)).toEqual([
    session,
    "workspace",
    "classroom",
    "Nhóm 1".normalize("NFC"),
  ]);
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đã tạo nhóm");
  expect(container.textContent).toContain("Nhóm 1");
  expect(container.textContent).toContain("0 học sinh");
});

it("blocks blank and over-long names client-side with a field error", async () => {
  mocks.create.mockResolvedValue({ ...summary, id: "group-2", name: "ấ".repeat(100), members: [] });
  await render();
  await submitCreate("   ");
  const input = container.querySelector<HTMLInputElement>("#group-name")!;
  expect(input.getAttribute("aria-invalid")).toBe("true");
  expect(container.querySelector("#group-name-error")?.textContent).toBe(
    "Tên nhóm phải có từ 1 đến 100 ký tự.",
  );
  await submitCreate("ấ".repeat(101));
  expect(container.querySelector("#group-name-error")).not.toBeNull();
  expect(mocks.create).not.toHaveBeenCalled();
  await submitCreate("ấ".repeat(100));
  expect(mocks.create).toHaveBeenCalledTimes(1);
});

it("shows the 409 name-taken message next to the field and keeps the input", async () => {
  mocks.create.mockRejectedValue(
    new ApiError(409, { code: "STUDENT_GROUP_NAME_TAKEN", detail: "Lớp đã có nhóm trùng tên." }),
  );
  await render();
  await submitCreate("nhóm 1");
  expect(container.querySelector("#group-name-error")?.textContent).toBe(
    "Lớp đã có nhóm trùng tên.",
  );
  expect(container.querySelector<HTMLInputElement>("#group-name")!.value).toBe("nhóm 1");
});

it("disables the create button while pending and sends once", async () => {
  let resolve: (value: StudentGroup) => void = () => {};
  mocks.create.mockReturnValue(new Promise<StudentGroup>((done) => (resolve = done)));
  await render();
  await submitCreate("Nhóm 2");
  expect(button("Đang tạo…")?.disabled).toBe(true);
  await act(async () =>
    container.querySelector("form")!.dispatchEvent(new Event("submit", { bubbles: true })),
  );
  expect(mocks.create).toHaveBeenCalledTimes(1);
  await act(async () => resolve({ ...summary, id: "group-2", name: "Nhóm 2", members: [] }));
  expect(button("Tạo nhóm")?.disabled).toBe(false);
});

it("renames inline with Enter and cancels with Escape returning focus", async () => {
  mocks.rename.mockResolvedValue({ ...detail, name: "Nhóm A" });
  await render();
  await click("Đổi tên");
  const input = container.querySelector<HTMLInputElement>("#group-rename-group-1")!;
  expect(input.value).toBe("Nhóm 1");
  await act(async () =>
    input.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true })),
  );
  await act(async () => new Promise<void>((done) => requestAnimationFrame(() => done())));
  expect(container.querySelector("#group-rename-group-1")).toBeNull();
  expect(document.activeElement?.textContent).toBe("Đổi tên");
  expect(mocks.rename).not.toHaveBeenCalled();

  await click("Đổi tên");
  const again = container.querySelector<HTMLInputElement>("#group-rename-group-1")!;
  await type(again, "Nhóm A");
  await act(async () =>
    again.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true })),
  );
  expect(mocks.rename).toHaveBeenCalledTimes(1);
  expect(mocks.rename.mock.calls[0].slice(3, 6)).toEqual(["classroom", "group-1", "Nhóm A"]);
  expect(mocks.list).toHaveBeenCalledTimes(2);
});

it("hides write controls for read-only teachers and archived classes", async () => {
  await render(false);
  expect(container.textContent).toContain("Bạn chỉ có quyền xem nhóm.");
  expect(container.querySelector("#group-name")).toBeNull();
  expect(button("Đổi tên")).toBeUndefined();
  await click("Xem thành viên");
  expect(container.textContent).toContain("Minh An");
  expect(button("Bỏ khỏi nhóm")).toBeUndefined();
  expect(container.textContent).not.toContain("Thêm học sinh vào nhóm");
  expect(mocks.roster).not.toHaveBeenCalled();

  await act(async () => root.unmount());
  root = createRoot(container);
  classroom.status = "ARCHIVED";
  await render(true);
  expect(container.textContent).toContain("Lớp đã lưu trữ — nhóm chỉ để xem.");
  expect(container.querySelector("#group-name")).toBeNull();
  expect(button("Đổi tên")).toBeUndefined();
});

it("lists members, flags students who left the class and shows a load error with retry", async () => {
  mocks.list.mockRejectedValueOnce(new Error("Không thể tải danh sách nhóm."));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Không thể tải danh sách nhóm.",
  );
  await click("Thử lại");
  await click("Xem thành viên");
  expect(mocks.get.mock.calls[0].slice(3, 5)).toEqual(["classroom", "group-1"]);
  expect(container.textContent).toContain("Đang học");
  expect(container.textContent).toContain("Đã gỡ khỏi lớp");
  expect(container.textContent).toContain("Không nhận bài giao cho nhóm");
  expect(container.textContent).toContain("mi***@example.test");
});

it("adds only students not yet in this group and sends the ids once while pending", async () => {
  let resolve: (value: StudentGroup) => void = () => {};
  mocks.add.mockReturnValue(new Promise<StudentGroup>((done) => (resolve = done)));
  await render();
  await click("Xem thành viên");
  const picker = container.querySelector("fieldset")!;
  const names = [...picker.querySelectorAll("label")].map((item) => item.textContent);
  expect(names.join()).toContain("Thanh Bình");
  expect(names.join()).toContain("Lan Chi");
  expect(names.join()).not.toContain("Minh An");
  expect(names.join()).not.toContain("Học sinh cũ");
  expect(button("Thêm 0 học sinh")?.disabled).toBe(true);

  await type(container.querySelector<HTMLInputElement>("#group-candidate")!, "bình");
  expect(picker.querySelectorAll("label")).toHaveLength(1);
  await act(async () => picker.querySelector<HTMLInputElement>('[type="checkbox"]')!.click());
  await type(container.querySelector<HTMLInputElement>("#group-candidate")!, "");
  const boxes = picker.querySelectorAll<HTMLInputElement>('[type="checkbox"]');
  await act(async () => boxes[1].click());
  await click("Thêm 2 học sinh");
  expect(button("Đang thêm…")?.disabled).toBe(true);
  await act(async () => button("Đang thêm…")!.click());
  expect(mocks.add).toHaveBeenCalledTimes(1);
  expect(mocks.add.mock.calls[0][5]).toEqual(["enrollment-binh", "enrollment-chi"]);
  await act(async () =>
    resolve({
      ...detail,
      memberCount: 3,
      members: [
        ...detail.members,
        { ...detail.members[0], enrollmentId: "enrollment-binh", studentDisplayName: "Thanh Bình" },
        { ...detail.members[0], enrollmentId: "enrollment-chi", studentDisplayName: "Lan Chi" },
      ],
    }),
  );
  expect(container.querySelector('[role="status"]')?.textContent).toBe(
    "Đã thêm 2 học sinh vào nhóm.",
  );
  expect(container.textContent).toContain("Tất cả học sinh đang học đã ở trong nhóm.");
  expect(mocks.list).toHaveBeenCalledTimes(2);
});

it("confirms before removing a member and refreshes the detail", async () => {
  mocks.remove.mockResolvedValue(undefined);
  await render();
  await click("Xem thành viên");
  const removeButton = container.querySelector<HTMLButtonElement>(
    'button[aria-label="Bỏ Minh An khỏi nhóm"]',
  )!;
  await act(async () => removeButton.click());
  const dialog = document.querySelector("dialog[open]")!;
  expect(dialog.textContent).toContain("Bỏ học sinh khỏi nhóm?");
  const confirm = [...dialog.querySelectorAll("button")].find(
    (item) => item.textContent === "Bỏ khỏi nhóm",
  )!;
  await act(async () => confirm.click());
  expect(mocks.remove).toHaveBeenCalledTimes(1);
  expect(mocks.remove.mock.calls[0].slice(3, 6)).toEqual(["classroom", "group-1", "enrollment-an"]);
  expect(mocks.get).toHaveBeenCalledTimes(2);
  expect(mocks.list).toHaveBeenCalledTimes(2);
});

it("shows the empty-group state without errors", async () => {
  mocks.get.mockResolvedValue({ ...detail, memberCount: 0, members: [] });
  await render();
  await click("Xem thành viên");
  expect(container.textContent).toContain("Nhóm chưa có học sinh");
  expect(container.textContent).toContain(
    "Nhóm trống vẫn được lưu; bài giao cho nhóm sẽ không có người nhận cho đến khi bạn thêm học sinh.",
  );
  expect(container.querySelector('[role="alert"]')).toBeNull();
  await click("Tất cả nhóm");
  expect(container.textContent).toContain("Nhóm học sinh");
});
