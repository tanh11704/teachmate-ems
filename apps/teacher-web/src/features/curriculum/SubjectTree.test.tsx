// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { waitFor } from "@testing-library/react";
import type { Concept, Subject, SubjectTree as Tree } from "./api";
import { SubjectTree } from "./SubjectTree";

const mocks = vi.hoisted(() => ({
  getTree: vi.fn(),
  createTopic: vi.fn(),
  deleteTopic: vi.fn(),
  reorderTopics: vi.fn(),
  updateConcept: vi.fn(),
  archiveConcept: vi.fn(),
  restoreConcept: vi.fn(),
  reorderConcepts: vi.fn(),
  deleteConcept: vi.fn(),
  listSubjectChanges: vi.fn(),
  listConceptChanges: vi.fn(),
  getPrerequisites: vi.fn(),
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
const concept: Concept = {
  id: "concept-1",
  subjectId: "subject-1",
  lessonId: "lesson-1",
  name: "Mệnh đề phủ định",
  description: "Phủ định của một mệnh đề",
  sortOrder: 0,
  status: "ACTIVE",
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
  const emptyHistory = {
    items: [],
    page: 0,
    size: 20,
    totalItems: 0,
    totalPages: 0,
    hasNext: false,
  };
  mocks.listSubjectChanges.mockResolvedValue(emptyHistory);
  mocks.listConceptChanges.mockResolvedValue(emptyHistory);
  mocks.getPrerequisites.mockResolvedValue({ prerequisites: [], dependents: [] });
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

it("opens subject history lazily for a reader and reloads on reopening", async () => {
  await render(false);
  expect(mocks.listSubjectChanges).not.toHaveBeenCalled();
  const trigger = button("Lịch sử thay đổi");
  trigger.focus();
  await act(async () => trigger.click());
  expect(mocks.listSubjectChanges).toHaveBeenCalledWith(subject.id, 0, 20, expect.any(AbortSignal));
  const dialogs = container.querySelectorAll("dialog");
  await act(async () =>
    dialogs[dialogs.length - 1].dispatchEvent(
      new Event("cancel", { cancelable: true, bubbles: true }),
    ),
  );
  await waitFor(() => expect(document.activeElement).toBe(trigger));
  await act(async () => trigger.click());
  expect(mocks.listSubjectChanges).toHaveBeenCalledTimes(2);
});

it.each(["ACTIVE", "ARCHIVED"] as const)(
  "opens %s concept history even for a reader of an archived subject",
  async (status) => {
    const tree = treeOf("ARCHIVED");
    tree.chapters[1].lessons[0].concepts[0] = { ...concept, status };
    mocks.getTree.mockResolvedValue(tree);
    await render(false);
    if (status === "ARCHIVED")
      await act(async () =>
        container.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click(),
      );
    expect(mocks.listConceptChanges).not.toHaveBeenCalled();
    await act(async () => button(`Lịch sử thay đổi “${concept.name}”`).click());
    expect(mocks.listConceptChanges).toHaveBeenCalledWith(
      concept.id,
      0,
      20,
      expect.any(AbortSignal),
    );
    expect(mocks.listSubjectChanges).not.toHaveBeenCalled();
    expect(container.textContent).toContain("Chưa có thay đổi nào");
  },
);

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
  expect(labels).not.toContain("Ẩn khỏi chương trình");
  expect(labels).not.toContain("Hiện lại");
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

it("archives a concept, reloads and hides it until archived concepts are shown", async () => {
  const archived = treeOf("ACTIVE");
  archived.chapters[1].lessons[0].concepts[0] = { ...concept, status: "ARCHIVED" };
  mocks.getTree.mockResolvedValueOnce(treeOf("ACTIVE")).mockResolvedValue(archived);
  mocks.archiveConcept.mockResolvedValue({});
  await render();
  await act(async () => button(`Ẩn khỏi chương trình “${concept.name}”`).click());
  expect(mocks.archiveConcept).toHaveBeenCalledWith(concept.id);
  expect(mocks.getTree).toHaveBeenCalledTimes(2);
  expect(container.querySelector('[aria-label="Cây chương trình"]')?.textContent).not.toContain(
    concept.name,
  );
  const filter = container.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
  expect(filter.checked).toBe(false);
  expect(document.activeElement).toBe(filter);
  await act(async () => filter.click());
  expect(container.querySelector('[aria-label="Cây chương trình"]')?.textContent).toContain(
    "Đã ẩn",
  );
  expect(button(`Hiện lại “${concept.name}”`)).toBeTruthy();
  expect(
    container.querySelector(`button[aria-label="Sửa khái niệm “${concept.name}”"]`),
  ).toBeNull();
});

it("restores an archived concept and makes its edit action available again", async () => {
  const archived = treeOf("ACTIVE");
  archived.chapters[1].lessons[0].concepts[0] = { ...concept, status: "ARCHIVED" };
  mocks.getTree.mockResolvedValueOnce(archived).mockResolvedValue(treeOf("ACTIVE"));
  mocks.restoreConcept.mockResolvedValue({});
  await render();
  await act(async () =>
    container.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click(),
  );
  await act(async () => button(`Hiện lại “${concept.name}”`).click());
  expect(mocks.restoreConcept).toHaveBeenCalledWith(concept.id);
  expect(button(`Sửa khái niệm “${concept.name}”`)).toBeTruthy();
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đã hiện lại");
});

it("shows a restore conflict and keeps the concept archived", async () => {
  const archived = treeOf("ACTIVE");
  archived.chapters[1].lessons[0].concepts[0] = { ...concept, status: "ARCHIVED" };
  mocks.getTree.mockResolvedValue(archived);
  mocks.restoreConcept.mockRejectedValue(
    new ApiError(422, {
      code: "CURRICULUM_NAME_DUPLICATE",
      detail: "Tên đã tồn tại trong bài học.",
    }),
  );
  await render();
  await act(async () =>
    container.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click(),
  );
  await act(async () => button(`Hiện lại “${concept.name}”`).click());
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Tên đã tồn tại trong bài học.",
  );
  expect(button(`Hiện lại “${concept.name}”`).disabled).toBe(false);
  expect(mocks.getTree).toHaveBeenCalledTimes(1);
});

it("sends every sibling ID when moving between visible concepts while archived ones are filtered", async () => {
  const tree = treeOf("ACTIVE");
  tree.chapters[1].lessons[0].concepts = [
    concept,
    { ...concept, id: "hidden", name: "Đã ẩn riêng", status: "ARCHIVED", sortOrder: 1 },
    { ...concept, id: "visible-2", name: "Mệnh đề khác", sortOrder: 2 },
  ];
  mocks.getTree.mockResolvedValue(tree);
  mocks.reorderConcepts.mockResolvedValue([]);
  await render();
  expect(container.querySelector('[aria-label="Cây chương trình"]')?.textContent).not.toContain(
    "Đã ẩn riêng",
  );
  await act(async () => button(`Đưa khái niệm “${concept.name}” xuống dưới`).click());
  expect(mocks.reorderConcepts).toHaveBeenCalledWith("lesson-1", [
    "visible-2",
    "hidden",
    concept.id,
  ]);
});

it("disables archive while saving and displays a revoked-permission error", async () => {
  let reject!: (reason: unknown) => void;
  mocks.archiveConcept.mockReturnValue(
    new Promise((_, rejectPromise) => {
      reject = rejectPromise;
    }),
  );
  await render();
  await act(async () => button(`Ẩn khỏi chương trình “${concept.name}”`).click());
  expect(button(`Ẩn khỏi chương trình “${concept.name}”`).disabled).toBe(true);
  await act(async () => button(`Ẩn khỏi chương trình “${concept.name}”`).click());
  expect(mocks.archiveConcept).toHaveBeenCalledTimes(1);
  await act(async () => reject(new ApiError(403, { detail: "Bạn không còn quyền chỉnh sửa." })));
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Bạn không còn quyền chỉnh sửa.",
  );
});

async function refuseUsedConceptDelete(status: Concept["status"] = "ACTIVE") {
  mocks.deleteConcept.mockRejectedValue(
    new ApiError(409, {
      code: "CURRICULUM_CONCEPT_IN_USE",
      detail: "Khái niệm đang được sử dụng.",
    }),
  );
  await render();
  if (status === "ARCHIVED")
    await act(async () =>
      container.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click(),
    );
  const trigger = button(`Xóa khái niệm “${concept.name}”`);
  trigger.focus();
  await act(async () => trigger.click());
  await act(async () => button("Xóa khái niệm").click());
  return trigger;
}

it("offers archive after a used-concept delete fails and restores focus after the row disappears", async () => {
  const archived = treeOf("ACTIVE");
  archived.chapters[1].lessons[0].concepts[0] = { ...concept, status: "ARCHIVED" };
  mocks.getTree.mockResolvedValueOnce(treeOf("ACTIVE")).mockResolvedValue(archived);
  mocks.archiveConcept.mockResolvedValue({});
  await refuseUsedConceptDelete();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Không thể xóa khái niệm",
  );
  expect(document.activeElement).toBe(button("Ẩn khỏi chương trình"));
  expect(container.textContent).toContain("đề và báo cáo cũ giữ nguyên");
  expect(mocks.archiveConcept).not.toHaveBeenCalled();
  await act(async () => button("Ẩn khỏi chương trình").click());
  expect(mocks.deleteConcept).toHaveBeenCalledTimes(1);
  expect(mocks.archiveConcept).toHaveBeenCalledWith(concept.id);
  expect(mocks.getTree).toHaveBeenCalledTimes(2);
  expect(container.querySelector('[aria-label="Cây chương trình"]')?.textContent).not.toContain(
    concept.name,
  );
  await waitFor(() =>
    expect(document.activeElement).toBe(container.querySelector('input[type="checkbox"]')),
  );
});

it("cancels the archive suggestion without mutating and returns focus to the delete trigger", async () => {
  const trigger = await refuseUsedConceptDelete();
  await act(async () => button("Hủy").click());
  expect(mocks.archiveConcept).not.toHaveBeenCalled();
  expect(mocks.getTree).toHaveBeenCalledTimes(1);
  await waitFor(() => expect(document.activeElement).toBe(trigger));
});

it("keeps the archive choice on failure, blocks duplicate submits and allows retry", async () => {
  let reject!: (reason: unknown) => void;
  mocks.archiveConcept
    .mockReturnValueOnce(
      new Promise((_, fail) => {
        reject = fail;
      }),
    )
    .mockResolvedValue({});
  await refuseUsedConceptDelete();
  const archive = button("Ẩn khỏi chương trình");
  await act(async () => archive.click());
  expect(archive.disabled).toBe(true);
  expect(button("Hủy").disabled).toBe(true);
  await act(async () => archive.click());
  expect(mocks.archiveConcept).toHaveBeenCalledTimes(1);
  await act(async () => reject(new ApiError(503, { detail: "Không thể ẩn lúc này." })));
  expect(container.querySelector('[role="alert"]')?.textContent).toBe("Không thể ẩn lúc này.");
  expect(button("Ẩn khỏi chương trình").disabled).toBe(false);
  await act(async () => button("Ẩn khỏi chương trình").click());
  expect(mocks.archiveConcept).toHaveBeenCalledTimes(2);
  expect(mocks.deleteConcept).toHaveBeenCalledTimes(1);
});

it("does not offer archive for a different delete error code", async () => {
  mocks.deleteConcept.mockRejectedValue(
    new ApiError(409, { code: "CURRICULUM_SUBJECT_ARCHIVED", detail: "Môn đã được lưu trữ." }),
  );
  await render();
  await act(async () => button(`Xóa khái niệm “${concept.name}”`).click());
  await act(async () => button("Xóa khái niệm").click());
  expect(container.querySelector('[role="alert"]')?.textContent).toBe("Môn đã được lưu trữ.");
  expect(
    [...container.querySelectorAll("button")].some(
      (item) => !item.hasAttribute("aria-label") && item.textContent === "Ẩn khỏi chương trình",
    ),
  ).toBe(false);
});

it("does not offer another archive or report success when a used concept is already archived", async () => {
  const tree = treeOf("ACTIVE");
  tree.chapters[1].lessons[0].concepts = [{ ...concept, status: "ARCHIVED" }];
  mocks.getTree.mockResolvedValue(tree);
  await refuseUsedConceptDelete("ARCHIVED");
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(
    "Khái niệm đang được sử dụng.",
  );
  expect(mocks.archiveConcept).not.toHaveBeenCalled();
  expect(container.querySelector('[role="status"]')).toBeNull();
  expect(container.textContent).not.toContain("Không thể xóa khái niệm");
});

it("explains hidden children and lets the teacher reveal them after a refused lesson delete", async () => {
  const tree = treeOf("ACTIVE");
  tree.chapters[1].lessons[0].concepts = [{ ...concept, status: "ARCHIVED" }];
  mocks.getTree.mockResolvedValue(tree);
  mocks.deleteTopic.mockRejectedValue(
    new ApiError(409, {
      code: "CURRICULUM_HAS_CHILDREN",
      detail: "Bài học vẫn còn khái niệm bên trong.",
    }),
  );
  await render();
  expect(container.textContent).toContain("Bài này có khái niệm đã ẩn.");
  await act(async () => button("Xóa bài học “Bài 1”").click());
  await act(async () => button("Xóa bài học").click());
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("vẫn còn khái niệm");
  await act(async () => button("Hiện cả khái niệm đã ẩn").click());
  expect(button(`Hiện lại “${concept.name}”`)).toBeTruthy();
  expect(document.activeElement).toBe(container.querySelector('input[type="checkbox"]'));
});

it("opens cross-subject prerequisites and retargets when clicking a link from another subject", async () => {
  mocks.getPrerequisites
    .mockResolvedValueOnce({
      prerequisites: [
        {
          id: "other-concept",
          name: "Đạo hàm",
          status: "ACTIVE",
          lessonId: "l-other",
          lessonName: "Bài 1",
          subjectId: "subject-11",
          subjectName: "Toán",
          subjectGradeLevel: "Lớp 11",
          subjectStatus: "ACTIVE",
        },
      ],
      dependents: [],
    })
    .mockResolvedValueOnce({ prerequisites: [], dependents: [] });
  await render();
  await act(async () => button(`Tiên quyết “${concept.name}”`).click());
  expect(container.textContent).toContain("Môn khác: Toán · Lớp 11");
  await act(async () => button("Đạo hàm").click());
  expect(mocks.getPrerequisites).toHaveBeenLastCalledWith("other-concept", expect.any(AbortSignal));
  expect(container.textContent).toContain("Tiên quyết: Đạo hàm");
});
