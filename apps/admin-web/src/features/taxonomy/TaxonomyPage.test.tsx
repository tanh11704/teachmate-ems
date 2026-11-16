// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { DraftSubject, DraftTree } from "./api";
import { TaxonomyPage } from "./TaxonomyPage";

const mocks = vi.hoisted(() => ({
  listSubjects: vi.fn(),
  getTree: vi.fn(),
  addConcept: vi.fn(),
  renameTopic: vi.fn(),
  reorderTopics: vi.fn(),
  reorderConcepts: vi.fn(),
  archiveConcept: vi.fn(),
  restoreConcept: vi.fn(),
  deleteConcept: vi.fn(),
  createSubject: vi.fn(),
  listReleases: vi.fn(),
  getPrerequisites: vi.fn(),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  draftApi: () => mocks,
}));

const math: DraftSubject = {
  id: "math",
  name: "Toán",
  gradeLevel: "Lớp 12",
  framework: "GDPT 2018",
  status: "ACTIVE",
};
const biology: DraftSubject = { ...math, id: "biology", name: "Sinh học" };
const concept = (id: string, name: string, status: "ACTIVE" | "ARCHIVED" = "ACTIVE") => ({
  id,
  name,
  description: null,
  sortOrder: 0,
  status,
});
const mathTree: DraftTree = {
  subject: math,
  chapters: [
    {
      id: "c1",
      name: "Ứng dụng đạo hàm",
      sortOrder: 0,
      lessons: [
        {
          id: "b1",
          name: "Tính đơn điệu",
          sortOrder: 0,
          concepts: [concept("k1", "Cực trị"), concept("k2", "Điểm uốn", "ARCHIVED")],
        },
      ],
    },
    { id: "c2", name: "Nguyên hàm", sortOrder: 1, lessons: [] },
  ],
};
let container: HTMLDivElement;
let root: Root;

function sessionWith(workspaceType: "PERSONAL" | "PLATFORM"): LoginSession {
  return {
    accessToken: "token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "admin",
      email: "admin@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "platform",
          workspaceName: "Nền tảng TeachMate",
          workspaceType,
          roles: ["SYSTEM_ADMIN"],
          permissions: ["CONTENT_PUBLISH"],
        },
      ],
    },
  };
}
async function render(workspaceType: "PERSONAL" | "PLATFORM" = "PLATFORM") {
  await act(async () => root.render(<TaxonomyPage session={sessionWith(workspaceType)} />));
}
function button(name: string) {
  return [...container.querySelectorAll("button")].find(
    (item) => item.getAttribute("aria-label") === name || item.textContent === name,
  )!;
}
async function click(target: HTMLElement) {
  await act(async () => target.click());
}
async function type(value: string, selector = "form input") {
  const input = container.querySelector<HTMLInputElement>(selector)!;
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set;
  await act(async () => {
    setter?.call(input, value);
    input.dispatchEvent(new Event("input", { bubbles: true }));
  });
}
async function submit() {
  await act(async () => container.querySelector("form")!.requestSubmit());
}
async function escape() {
  await act(async () =>
    container
      .querySelector("form input")!
      .dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true })),
  );
}

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  for (const action of [
    mocks.reorderTopics,
    mocks.reorderConcepts,
    mocks.archiveConcept,
    mocks.restoreConcept,
  ])
    action.mockResolvedValue({});
  mocks.listReleases.mockResolvedValue({ items: [], hasNext: false, totalItems: 0 });
  mocks.listSubjects.mockResolvedValue([math, biology]);
  mocks.getTree.mockImplementation((id: string) =>
    Promise.resolve(id === "math" ? mathTree : { subject: biology, chapters: [] }),
  );
  mocks.addConcept.mockResolvedValue({});
  mocks.getPrerequisites.mockResolvedValue({ prerequisites: [], dependents: [] });
  mocks.renameTopic.mockResolvedValue({});
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
it("opens prerequisites from the concept outline", async () => {
  await render();
  await click(button("Tiên quyết “Cực trị”"));
  expect(container.textContent).toContain("Tiên quyết: Cực trị");
  expect(mocks.getPrerequisites).toHaveBeenCalledWith("k1", expect.any(AbortSignal));
});

afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

it("explains how to get access when the account has no platform workspace", async () => {
  await render("PERSONAL");
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Tài khoản chưa được cấp quyền quản lý chương trình chuẩn",
  );
  expect(mocks.listSubjects).not.toHaveBeenCalled();
});

it("shows the steps and the first subject with one chapter open", async () => {
  await render();
  expect(container.querySelector('[aria-current="step"]')?.textContent).toContain("Soạn nội dung");
  expect(container.querySelector("h2")?.textContent).toBe("Toán");
  const toggles = container.querySelectorAll("[aria-expanded]");
  expect([...toggles].map((item) => item.getAttribute("aria-expanded"))).toEqual(["true", "false"]);
  expect(container.textContent).toContain("Đang ẩn – giáo viên không thấy");
  expect(button("Đổi tên kiến thức “Điểm uốn”")).toBeUndefined();

  await click(toggles[1] as HTMLElement);
  expect(toggles[1].getAttribute("aria-expanded")).toBe("true");

  mocks.getTree.mockReturnValueOnce(new Promise(() => {}));
  const picker = container.querySelector('[role="group"][aria-label="Chọn môn học"]')!;
  await click([...picker.querySelectorAll("button")][1]);
  expect(container.textContent).toContain("Đang tải môn “Sinh học”…");
  expect(container.textContent).not.toContain("Ứng dụng đạo hàm");
});

it("adds several items in a row, reloads the outline and returns focus on Esc", async () => {
  await render();
  const trigger = button("Thêm kiến thức vào “Tính đơn điệu”");
  await click(trigger);
  await type("Giá trị cực đại");
  await submit();

  expect(mocks.addConcept).toHaveBeenCalledWith("b1", "Giá trị cực đại");
  expect(mocks.getTree).toHaveBeenCalledTimes(2);
  expect(container.querySelector('[role="status"]')?.textContent).toBe(
    "✓ Đã thêm kiến thức “Giá trị cực đại”.",
  );
  expect(container.querySelector<HTMLInputElement>("form input")?.value).toBe("");
  await escape();
  expect(container.querySelector("form")).toBeNull();
  expect(document.activeElement?.id).toBe(trigger.id);
});

it("renames in place with Enter and cancels with Esc", async () => {
  await render();
  await click(button("Đổi tên bài “Tính đơn điệu”"));
  await type("Bỏ đi");
  await escape();
  expect(mocks.renameTopic).not.toHaveBeenCalled();
  expect(document.activeElement?.id).toBe("rename-b1");

  await click(button("Đổi tên bài “Tính đơn điệu”"));
  expect(container.querySelector<HTMLInputElement>("form input")?.value).toBe("Tính đơn điệu");
  await type("Sự đồng biến, nghịch biến");
  await submit();
  expect(mocks.renameTopic).toHaveBeenCalledWith("b1", "Sự đồng biến, nghịch biến");
  expect(container.querySelector("form")).toBeNull();
});

it("saves once when Enter is pressed again while saving and keeps the form after a conflict", async () => {
  let fail!: (reason: unknown) => void;
  mocks.addConcept.mockReturnValueOnce(new Promise((_, reject) => (fail = reject)));
  await render();
  await click(button("Thêm kiến thức vào “Tính đơn điệu”"));
  await type("Cực trị");
  await submit();
  await submit();
  expect(mocks.addConcept).toHaveBeenCalledTimes(1);
  expect(container.querySelector('form button[type="submit"]')?.textContent).toBe("Đang lưu…");

  await act(async () =>
    fail(new ApiError(409, { detail: "Đã có kiến thức cùng tên trong bài này." })),
  );
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Đã có kiến thức cùng tên trong bài này.",
  );
  expect(container.querySelector<HTMLInputElement>("form input")?.value).toBe("Cực trị");
});

it.each([
  [403, "Nếu vừa được cấp quyền, hãy đăng xuất rồi đăng nhập lại.", false],
  [500, "Máy chủ đang bận.", true],
])(
  "explains a %i while loading and offers a retry only when it helps",
  async (status, text, retry) => {
    mocks.listSubjects.mockRejectedValueOnce(new ApiError(status, { detail: "Máy chủ đang bận." }));
    await render();
    expect(container.querySelector('[role="alert"]')?.textContent).toContain(text);
    expect(Boolean(button("Thử lại"))).toBe(retry);
    if (!retry) return;
    await click(button("Thử lại"));
    expect(container.querySelector("h2")?.textContent).toBe("Toán");
  },
);

it("moves rows up and down, disables the ends and keeps focus on the moved row", async () => {
  const swapped = { ...mathTree, chapters: [...mathTree.chapters].reverse() };
  await render();
  expect(button("Đưa chương “Ứng dụng đạo hàm” lên trên").disabled).toBe(true);
  mocks.getTree.mockResolvedValueOnce(swapped);
  await click(button("Đưa chương “Ứng dụng đạo hàm” xuống dưới"));
  expect(mocks.reorderTopics).toHaveBeenCalledWith("math", null, ["c2", "c1"]);
  expect(document.activeElement?.id).toBe("up-c1");
  expect(container.querySelector('[role="status"]')?.textContent).toContain("xuống dưới");

  await click(button("Đưa kiến thức “Cực trị” xuống dưới"));
  expect(mocks.reorderConcepts).toHaveBeenCalledWith("b1", ["k2", "k1"]);
});

it("hides a concept from teachers and shows a hidden one again", async () => {
  await render();
  await click(button("Ẩn kiến thức “Cực trị” khỏi giáo viên"));
  expect(mocks.archiveConcept).toHaveBeenCalledWith("k1");
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đã ẩn “Cực trị”.");
  await click(button("Hiện lại kiến thức “Điểm uốn”"));
  expect(mocks.restoreConcept).toHaveBeenCalledWith("k2");
});

it("deletes only after confirmation and explains why a used concept cannot be deleted", async () => {
  mocks.deleteConcept.mockRejectedValue(
    new ApiError(409, { code: "CURRICULUM_CONCEPT_IN_USE", detail: "concept" }),
  );
  await render();
  await click(button("Xóa kiến thức “Cực trị”"));
  expect(container.querySelector("dialog")?.textContent).toContain(
    "Giáo viên vẫn thấy mục này cho tới lần phát hành tới.",
  );
  await click(button("Hủy"));
  expect(mocks.deleteConcept).not.toHaveBeenCalled();

  await click(button("Xóa kiến thức “Cực trị”"));
  await click(button("Xóa kiến thức"));
  expect(mocks.deleteConcept).toHaveBeenCalledWith("k1");
  expect(container.querySelector("dialog")).toBeNull();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("bấm “Ẩn”");
});

it("adds a subject, opens it and returns focus to the add button on Esc", async () => {
  const physics: DraftSubject = { ...math, id: "physics", name: "Vật lí" };
  mocks.createSubject.mockResolvedValue(physics);
  await render();
  await click(button("+ Thêm môn học"));
  expect(container.querySelector<HTMLInputElement>('input[name="framework"]')?.value).toBe(
    "GDPT 2018",
  );
  await type("Vật lí", 'input[name="name"]');
  await type("Lớp 12", 'input[name="gradeLevel"]');
  mocks.listSubjects.mockResolvedValue([math, biology, physics]);
  mocks.getTree.mockImplementation((id: string) =>
    Promise.resolve(id === "physics" ? { subject: physics, chapters: [] } : mathTree),
  );
  await submit();
  expect(mocks.createSubject).toHaveBeenCalledWith({
    name: "Vật lí",
    gradeLevel: "Lớp 12",
    framework: "GDPT 2018",
  });
  expect(container.querySelector('form[aria-label="Thêm môn học"]')).toBeNull();
  expect(container.querySelector("h2")?.textContent).toBe("Vật lí");
  expect(document.activeElement?.textContent).toBe("+ Thêm môn học");

  await click(button("+ Thêm môn học"));
  await escape();
  expect(document.activeElement?.textContent).toBe("+ Thêm môn học");
});
