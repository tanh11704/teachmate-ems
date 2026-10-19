// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { Subject, SubjectTree as Tree } from "./api";
import { SubjectTree } from "./SubjectTree";

const mocks = vi.hoisted(() => ({
  getTree: vi.fn(),
  createTopic: vi.fn(),
  deleteTopic: vi.fn(),
  reorderTopics: vi.fn(),
  updateConcept: vi.fn(),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  curriculumApi: () => mocks,
}));

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const subject: Subject = {
  id: "subject-1",
  workspaceId: "workspace",
  name: "Toán",
  gradeLevel: "Lớp 10",
  framework: null,
  status: "ACTIVE",
  createdAt: "2026-10-18T00:00:00Z",
  updatedAt: "2026-10-18T00:00:00Z",
};
const concept = {
  id: "concept-1",
  subjectId: "subject-1",
  lessonId: "lesson-1",
  name: "Mệnh đề phủ định",
  description: "Phủ định của một mệnh đề",
  sortOrder: 0,
  createdAt: "2026-10-18T00:00:00Z",
  updatedAt: "2026-10-18T00:00:00Z",
};
function treeOf(status: Subject["status"]): Tree {
  return {
    subject: { ...subject, status },
    chapters: [
      {
        id: "chapter-2",
        name: "Chương 2. Hàm số",
        sortOrder: 0,
        lessons: [{ id: "lesson-2", name: "Bài 2", sortOrder: 0, concepts: [] }],
      },
      {
        id: "chapter-1",
        name: "Chương 1. Mệnh đề",
        sortOrder: 1,
        lessons: [{ id: "lesson-1", name: "Bài 1", sortOrder: 0, concepts: [concept] }],
      },
    ],
  };
}
let container: HTMLDivElement;
let root: Root;

async function render(canAuthor = true) {
  await act(async () =>
    root.render(
      <SubjectTree
        canAuthor={canAuthor}
        session={session}
        subject={subject}
        tenantId="workspace"
        onClose={() => undefined}
      />,
    ),
  );
}

function button(label: string) {
  const found = [...container.querySelectorAll("button")].find(
    (item) =>
      item.getAttribute("aria-label") === label ||
      (!item.hasAttribute("aria-label") && item.textContent === label),
  );
  if (!found) throw new Error(`Missing button ${label}`);
  return found;
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.getTree.mockResolvedValue(treeOf("ACTIVE"));
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

it("renders chapters, lessons and concepts in server order", async () => {
  await render();

  const tree = container.querySelector('[aria-label="Cây chương trình"]');
  expect([...(tree?.querySelectorAll("h3") ?? [])].map((item) => item.textContent)).toEqual([
    "Chương 2. Hàm số",
    "Chương 1. Mệnh đề",
  ]);
  expect(tree?.textContent).toContain("Bài 1");
  expect(tree?.textContent).toContain("Phủ định của một mệnh đề");
});

it("adds a lesson under its chapter and reloads the tree", async () => {
  mocks.createTopic.mockResolvedValue({});
  await render();

  await act(async () => button("+Thêm bài học vào “Chương 2. Hàm số”").click());
  const input = container.querySelector<HTMLInputElement>("#add-lesson-name")!;
  expect(input.placeholder).toBe("Ví dụ: Bài 1. Mệnh đề");
  input.value = "Bài 1. Hàm số";
  await act(async () => input.form?.requestSubmit());

  expect(mocks.createTopic).toHaveBeenCalledWith("subject-1", {
    parentId: "chapter-2",
    name: "Bài 1. Hàm số",
  });
  expect(mocks.getTree).toHaveBeenCalledTimes(2);
  expect(container.querySelector('[role="status"]')?.textContent).toContain(
    "Đã thêm bài học “Bài 1. Hàm số”",
  );
  // The form stays open and empty so the next lesson can be typed straight away.
  expect(container.querySelector<HTMLInputElement>("#add-lesson-name")?.value).toBe("");
});

it("explains a refused delete with the server message", async () => {
  mocks.deleteTopic.mockRejectedValue(
    new ApiError(409, {
      code: "CURRICULUM_HAS_CHILDREN",
      detail: "Chương còn bài học, không thể xóa.",
    }),
  );
  await render();

  await act(async () => button("Xóa chương “Chương 1. Mệnh đề”").click());
  await act(async () => button("Xóa chương").click());

  expect(mocks.deleteTopic).toHaveBeenCalledWith("chapter-1");
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Chương còn bài học, không thể xóa.",
  );
});

it.each([
  { case: "archived subject", status: "ARCHIVED" as const, canAuthor: true },
  { case: "reader", status: "ACTIVE" as const, canAuthor: false },
])("hides editing actions for a $case", async ({ status, canAuthor }) => {
  mocks.getTree.mockResolvedValue(treeOf(status));
  await render(canAuthor);

  const labels = [...container.querySelectorAll("button")].map((item) => item.textContent);
  expect(labels).not.toContain("Sửa");
  expect(labels.some((label) => label?.includes("Thêm"))).toBe(false);
});

it("moves a chapter down by sending the swapped sibling order", async () => {
  mocks.reorderTopics.mockResolvedValue([]);
  await render();

  expect(button("Đưa chương “Chương 2. Hàm số” lên trên").disabled).toBe(true);
  await act(async () => button("Đưa chương “Chương 2. Hàm số” xuống dưới").click());

  expect(mocks.reorderTopics).toHaveBeenCalledWith("subject-1", null, ["chapter-1", "chapter-2"]);
  expect(mocks.getTree).toHaveBeenCalledTimes(2);
});

it("moves a concept to the lesson picked in the edit dialog", async () => {
  mocks.updateConcept.mockResolvedValue({});
  await render();

  await act(async () => button("Sửa khái niệm “Mệnh đề phủ định”").click());
  const parent = container.querySelector<HTMLSelectElement>("#node-parent")!;
  expect([...parent.options].map((option) => option.textContent)).toEqual([
    "Chương 2. Hàm số › Bài 2",
    "Chương 1. Mệnh đề › Bài 1",
  ]);
  parent.value = "lesson-2";
  await act(async () => parent.form?.requestSubmit());

  expect(mocks.updateConcept).toHaveBeenCalledWith("concept-1", {
    name: "Mệnh đề phủ định",
    description: "Phủ định của một mệnh đề",
    lessonId: "lesson-2",
  });
});
