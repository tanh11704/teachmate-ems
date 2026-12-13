// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type {
  Concept,
  ConceptPrerequisites as Links,
  PlatformSubject,
  PlatformTree,
  Subject,
  SubjectTree,
} from "./api";
import { ConceptPrerequisites, type PrerequisiteTarget } from "./ConceptPrerequisites";

const mocks = vi.hoisted(() => ({
  get: vi.fn(),
  add: vi.fn(),
  remove: vi.fn(),
  listSubjects: vi.fn(),
  getTree: vi.fn(),
  listPlatformSubjects: vi.fn(),
  getPlatformTree: vi.fn(),
}));
vi.mock("./api", () => ({
  curriculumApi: () => ({
    getPrerequisites: mocks.get,
    addPrerequisite: mocks.add,
    removePrerequisite: mocks.remove,
    listSubjects: mocks.listSubjects,
    getTree: mocks.getTree,
    listPlatformSubjects: mocks.listPlatformSubjects,
    getPlatformTree: mocks.getPlatformTree,
  }),
}));

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const concepts: Concept[] = ["A", "B", "C", "D"].map((name, i) => ({
  id: name,
  name,
  subjectId: "subject",
  lessonId: "lesson",
  description: null,
  sortOrder: i,
  status: name === "D" ? "ARCHIVED" : "ACTIVE",
  createdAt: "",
  updatedAt: "",
}));
const links: Links = {
  prerequisites: [
    {
      id: "A",
      name: "A",
      status: "ARCHIVED",
      lessonId: "lesson",
      lessonName: "Bài",
      subjectId: "subject",
      subjectName: "Toán",
      subjectGradeLevel: "Lớp 12",
      subjectStatus: "ACTIVE",
    },
  ],
  dependents: [],
};
const otherSubjects: Subject[] = [
  {
    id: "subject",
    workspaceId: "workspace",
    name: "Toán",
    gradeLevel: "Lớp 12",
    framework: null,
    status: "ACTIVE",
    createdAt: "",
    updatedAt: "",
  },
  {
    id: "subject-arch",
    workspaceId: "workspace",
    name: "Sinh học",
    gradeLevel: "Lớp 10",
    framework: null,
    status: "ARCHIVED",
    createdAt: "",
    updatedAt: "",
  },
  {
    id: "subject-11",
    workspaceId: "workspace",
    name: "Toán",
    gradeLevel: "Lớp 11",
    framework: null,
    status: "ACTIVE",
    createdAt: "",
    updatedAt: "",
  },
  {
    id: "subject-10-phys",
    workspaceId: "workspace",
    name: "Vật lí",
    gradeLevel: "10",
    framework: null,
    status: "ACTIVE",
    createdAt: "",
    updatedAt: "",
  },
  {
    id: "subject-10-chem",
    workspaceId: "workspace",
    name: "Hóa học",
    gradeLevel: "Lớp 10",
    framework: null,
    status: "ACTIVE",
    createdAt: "",
    updatedAt: "",
  },
];
const math11Tree: SubjectTree = {
  subject: otherSubjects[2],
  chapters: [
    {
      id: "chap-11",
      name: "Chương Đạo hàm",
      sortOrder: 0,
      lessons: [
        {
          id: "lesson-11",
          name: "Bài Đạo hàm",
          sortOrder: 0,
          concepts: [
            {
              id: "dao-ham",
              subjectId: "subject-11",
              lessonId: "lesson-11",
              name: "Đạo hàm",
              description: null,
              sortOrder: 0,
              status: "ACTIVE",
              createdAt: "",
              updatedAt: "",
            },
            {
              id: "dao-ham-an",
              subjectId: "subject-11",
              lessonId: "lesson-11",
              name: "Đạo hàm ẩn",
              description: null,
              sortOrder: 1,
              status: "ARCHIVED",
              createdAt: "",
              updatedAt: "",
            },
          ],
        },
      ],
    },
  ],
};
const platformSubjects: PlatformSubject[] = [
  {
    id: "plat-math-11",
    name: "Toán",
    gradeLevel: "11",
    framework: "GDPT 2018",
    version: 3,
  },
  {
    id: "plat-phys-10",
    name: "Vật lí",
    gradeLevel: "Lớp 10",
    framework: "GDPT 2018",
    version: 3,
  },
];
const platformMathTree: PlatformTree = {
  version: 3,
  subject: platformSubjects[0],
  chapters: [
    {
      id: "plat-chap-1",
      name: "Chương Giới hạn và Đạo hàm",
      sortOrder: 0,
      lessons: [
        {
          id: "plat-lesson-1",
          name: "Bài Đạo hàm",
          sortOrder: 0,
          concepts: [
            {
              id: "P1",
              name: "Đạo hàm",
              description: null,
              sortOrder: 0,
            },
            {
              id: "P2",
              name: "Vi phân",
              description: null,
              sortOrder: 1,
            },
          ],
        },
      ],
    },
  ],
};
const navigate = vi.fn();
const openPlatform = vi.fn();
const defaultTarget: PrerequisiteTarget = {
  id: "B",
  name: "B",
  subjectId: "subject",
  status: "ACTIVE",
  subjectStatus: "ACTIVE",
};

function panel(canAuthor = true, target: PrerequisiteTarget = defaultTarget) {
  return render(
    <ConceptPrerequisites
      session={session}
      tenantId="workspace"
      target={target}
      lessons={[{ id: "lesson", name: "Bài", concepts }]}
      lessonsSubjectId="subject"
      canAuthor={canAuthor}
      onNavigate={navigate}
      onOpenPlatform={openPlatform}
      onClose={vi.fn()}
    />,
  );
}

beforeEach(() => {
  vi.resetAllMocks();
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.get.mockResolvedValue(links);
  mocks.add.mockResolvedValue(undefined);
  mocks.remove.mockResolvedValue(undefined);
  mocks.listSubjects.mockResolvedValue(otherSubjects);
  mocks.getTree.mockResolvedValue(math11Tree);
  mocks.listPlatformSubjects.mockResolvedValue(platformSubjects);
  mocks.getPlatformTree.mockResolvedValue(platformMathTree);
});
afterEach(cleanup);

it("filters the picker, shows archived links and navigates", async () => {
  panel();
  expect(await screen.findByText("đã ẩn")).toBeTruthy();
  expect(screen.getByRole("group", { name: "Bài" })).toBeTruthy();
  expect(screen.getByText("Bài")).toBeTruthy();
  expect(screen.getAllByRole("option").map((o) => o.textContent)).toEqual(["Chọn kiến thức…", "C"]);
  fireEvent.click(screen.getByRole("button", { name: "A" }));
  expect(navigate).toHaveBeenCalledWith(expect.objectContaining({ id: "A", subjectId: "subject" }));
});

it("renders cross-subject and archived-subject badges and navigates with subjectId", async () => {
  mocks.get.mockResolvedValue({
    prerequisites: [
      {
        id: "dao-ham",
        name: "Đạo hàm",
        status: "ACTIVE",
        lessonId: "lesson-11",
        lessonName: "Bài Đạo hàm",
        subjectId: "subject-11",
        subjectName: "Toán",
        subjectGradeLevel: "Lớp 11",
        subjectStatus: "ACTIVE",
      },
      {
        id: "old-phys",
        name: "Chuyển động",
        status: "ACTIVE",
        lessonId: "lesson-10",
        lessonName: "Bài Động học",
        subjectId: "subject-10-phys",
        subjectName: "Vật lí",
        subjectGradeLevel: "10",
        subjectStatus: "ARCHIVED",
      },
    ],
    dependents: [],
  });
  panel();
  expect(await screen.findByText("Môn khác: Toán · Lớp 11")).toBeTruthy();
  expect(screen.getByText("Môn khác: Vật lí · Lớp 10")).toBeTruthy();
  expect(screen.getByText("đã lưu trữ")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Đạo hàm" }));
  expect(navigate).toHaveBeenCalledWith(
    expect.objectContaining({ id: "dao-ham", subjectId: "subject-11" }),
  );
});

it("hides the add form and remove buttons when viewing a concept of an archived subject", async () => {
  mocks.get.mockResolvedValue({
    prerequisites: [
      {
        id: "pre-1",
        name: "Nền tảng",
        status: "ACTIVE",
        lessonId: "l1",
        lessonName: "Bài 1",
        subjectId: "subject-arch",
        subjectName: "Sinh học",
        subjectGradeLevel: "Lớp 10",
        subjectStatus: "ARCHIVED",
      },
    ],
    dependents: [],
  });
  panel(true, {
    id: "concept-in-arch",
    name: "Sinh học tế bào",
    subjectId: "subject-arch",
    status: "ACTIVE",
    subjectStatus: "ARCHIVED",
  });
  expect(await screen.findByText("Nền tảng")).toBeTruthy();
  expect(screen.queryByRole("combobox")).toBeNull();
  expect(screen.queryByRole("button", { name: "Xóa tiên quyết Nền tảng" })).toBeNull();
  expect(
    screen.getByText(
      "Môn học này đã lưu trữ nên chỉ xem được, không thể thêm hoặc xóa tiên quyết.",
    ),
  ).toBeTruthy();
});

it("adds and removes then reloads the lists", async () => {
  panel();
  await screen.findByText("đã ẩn");
  fireEvent.change(screen.getByLabelText("Chọn kiến thức cần học trước"), {
    target: { value: "C" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Thêm tiên quyết" }));
  await waitFor(() => expect(mocks.get).toHaveBeenCalledTimes(2));
  expect(mocks.add).toHaveBeenCalledWith("B", "C");
  expect(await screen.findByText("Đã thêm tiên quyết.")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Xóa tiên quyết A" }));
  await waitFor(() => expect(mocks.get).toHaveBeenCalledTimes(3));
  expect(mocks.remove).toHaveBeenCalledWith("B", "A");
  expect(await screen.findByText("Đã xóa tiên quyết.")).toBeTruthy();
});

it("supports picking and adding a prerequisite from another active subject", async () => {
  let resolveAdd: () => void = () => {};
  mocks.add.mockImplementationOnce(
    () =>
      new Promise<void>((done) => {
        resolveAdd = done;
      }),
  );
  panel();
  await screen.findByText("đã ẩn");

  fireEvent.click(screen.getByRole("radio", { name: "Tìm ở môn khác" }));
  const subjectSelect = await screen.findByLabelText("Chọn môn học");
  expect([...subjectSelect.querySelectorAll("option")].map((option) => option.textContent)).toEqual(
    ["Chọn môn học…", "Hóa học · Lớp 10", "Vật lí · Lớp 10", "Toán · Lớp 11"],
  );

  fireEvent.change(subjectSelect, { target: { value: "subject-11" } });
  expect(await screen.findByRole("group", { name: "Bài Đạo hàm" })).toBeTruthy();
  const conceptSelect = screen.getByLabelText("Chọn kiến thức cần học trước");
  expect([...conceptSelect.querySelectorAll("option")].map((option) => option.textContent)).toEqual(
    ["Chọn kiến thức…", "Đạo hàm"],
  );

  fireEvent.change(conceptSelect, { target: { value: "dao-ham" } });
  const submit = screen.getByRole("button", { name: "Thêm tiên quyết" });
  fireEvent.click(submit);

  expect(submit.hasAttribute("disabled")).toBe(true);
  expect(submit.textContent).toBe("Đang lưu…");
  expect(mocks.add).toHaveBeenCalledWith("B", "dao-ham");

  resolveAdd();
  await waitFor(() => expect(mocks.get).toHaveBeenCalledTimes(2));
  expect(await screen.findByText("Đã thêm tiên quyết.")).toBeTruthy();
});

it("shows empty message when another subject has no selectable concepts", async () => {
  mocks.getTree.mockResolvedValue({
    subject: otherSubjects[2],
    chapters: [{ id: "c1", name: "Chương", sortOrder: 0, lessons: [] }],
  });
  panel();
  await screen.findByText("đã ẩn");
  fireEvent.click(screen.getByRole("radio", { name: "Tìm ở môn khác" }));
  const subjectSelect = await screen.findByLabelText("Chọn môn học");
  fireEvent.change(subjectSelect, { target: { value: "subject-11" } });
  expect(await screen.findByText("Môn này chưa có kiến thức có thể chọn.")).toBeTruthy();
});

it("retries loading the other subject tree after a failure", async () => {
  mocks.getTree
    .mockRejectedValueOnce(new ApiError(500, { detail: "Không tải được cây môn học." }))
    .mockResolvedValueOnce(math11Tree);
  panel();
  await screen.findByText("đã ẩn");
  fireEvent.click(screen.getByRole("radio", { name: "Tìm ở môn khác" }));
  const subjectSelect = await screen.findByLabelText("Chọn môn học");
  fireEvent.change(subjectSelect, { target: { value: "subject-11" } });

  const alert = await screen.findByRole("alert");
  expect(alert.textContent).toContain("Không tải được cây môn học.");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));

  expect(await screen.findByRole("group", { name: "Bài Đạo hàm" })).toBeTruthy();
  expect(mocks.getTree).toHaveBeenCalledTimes(2);
});

it("loads the target subject tree when retargeted to another active subject", async () => {
  mocks.get.mockResolvedValue({ prerequisites: [], dependents: [] });
  panel(true, {
    id: "dao-ham",
    name: "Đạo hàm",
    subjectId: "subject-11",
    status: "ACTIVE",
    subjectStatus: "ACTIVE",
  });
  await waitFor(() =>
    expect(mocks.getTree).toHaveBeenCalledWith("subject-11", expect.any(AbortSignal)),
  );
  expect(await screen.findByText("Không còn kiến thức có thể chọn trong môn này.")).toBeTruthy();
});

it("preserves the server business message on mutation errors", async () => {
  mocks.add.mockRejectedValue(
    new ApiError(409, { detail: "Quan hệ tạo vòng lặp.", code: "CURRICULUM_PREREQUISITE_CYCLE" }),
  );
  panel();
  await screen.findByText("đã ẩn");
  fireEvent.change(screen.getByLabelText("Chọn kiến thức cần học trước"), {
    target: { value: "C" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Thêm tiên quyết" }));
  expect(await screen.findByRole("alert")).toHaveProperty(
    "textContent",
    expect.stringContaining("Quan hệ tạo vòng lặp."),
  );
});

it("offers only viewing without author permission", async () => {
  panel(false);
  await screen.findByText("đã ẩn");
  expect(screen.queryByRole("combobox")).toBeNull();
  expect(screen.queryByRole("radio")).toBeNull();
  expect(screen.queryByRole("button", { name: "Xóa tiên quyết A" })).toBeNull();
});

it("supports picking and adding a prerequisite from the standard curriculum", async () => {
  mocks.get.mockResolvedValue({
    prerequisites: [
      {
        id: "P2",
        name: "Vi phân",
        status: "ACTIVE",
        lessonId: "plat-lesson-1",
        lessonName: "Bài Đạo hàm",
        subjectId: "plat-math-11",
        subjectName: "Toán",
        subjectGradeLevel: "11",
        subjectStatus: "ACTIVE",
        source: "PLATFORM",
      },
    ],
    dependents: [],
  });
  panel();
  await screen.findByText("Vi phân");

  fireEvent.click(screen.getByRole("radio", { name: "Chương trình chuẩn" }));
  expect(
    screen.getByText("Kiến thức chuẩn chỉ xem được; bạn không sửa được nội dung của chúng."),
  ).toBeTruthy();
  const subjectSelect = await screen.findByLabelText("Chọn môn chương trình chuẩn");
  expect([...subjectSelect.querySelectorAll("option")].map((option) => option.textContent)).toEqual(
    ["Chọn môn học…", "Vật lí · Lớp 10", "Toán · Lớp 11"],
  );

  fireEvent.change(subjectSelect, { target: { value: "plat-math-11" } });
  expect(await screen.findByRole("group", { name: "Bài Đạo hàm" })).toBeTruthy();
  const conceptSelect = screen.getByLabelText("Chọn kiến thức cần học trước");
  expect([...conceptSelect.querySelectorAll("option")].map((option) => option.textContent)).toEqual(
    ["Chọn kiến thức…", "Đạo hàm"],
  );

  fireEvent.change(conceptSelect, { target: { value: "P1" } });
  fireEvent.click(screen.getByRole("button", { name: "Thêm tiên quyết" }));
  await waitFor(() => expect(mocks.get).toHaveBeenCalledTimes(2));
  expect(mocks.add).toHaveBeenCalledWith("B", "P1", "PLATFORM");
  expect(await screen.findByText("Đã thêm tiên quyết.")).toBeTruthy();
});

it("shows empty, 404 and retryable error states for platform candidates", async () => {
  mocks.listPlatformSubjects.mockResolvedValueOnce([]);
  panel();
  await screen.findByText("đã ẩn");
  fireEvent.click(screen.getByRole("radio", { name: "Chương trình chuẩn" }));
  expect(
    await screen.findByText("Chương trình chuẩn chưa có môn học nào được phát hành."),
  ).toBeTruthy();

  mocks.listPlatformSubjects.mockResolvedValueOnce(platformSubjects);
  fireEvent.click(screen.getByRole("radio", { name: "Cùng môn" }));
  fireEvent.click(screen.getByRole("radio", { name: "Chương trình chuẩn" }));
  const subjectSelect = await screen.findByLabelText("Chọn môn chương trình chuẩn");

  mocks.getPlatformTree.mockRejectedValueOnce(new ApiError(404, { detail: "Not found" }));
  fireEvent.change(subjectSelect, { target: { value: "plat-math-11" } });
  expect(await screen.findByText("Môn này chưa có kiến thức có thể chọn.")).toBeTruthy();

  mocks.getPlatformTree
    .mockRejectedValueOnce(new ApiError(500, { detail: "Không tải được cây chương trình chuẩn." }))
    .mockResolvedValueOnce(platformMathTree);
  fireEvent.change(subjectSelect, { target: { value: "plat-phys-10" } });
  const alert = await screen.findByRole("alert");
  expect(alert.textContent).toContain("Không tải được cây chương trình chuẩn.");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(await screen.findByRole("group", { name: "Bài Đạo hàm" })).toBeTruthy();
});

it("renders active and archived platform prerequisite links with read-only navigation", async () => {
  mocks.get.mockResolvedValue({
    prerequisites: [
      {
        id: "P1",
        name: "Đạo hàm",
        status: "ACTIVE",
        lessonId: "plat-lesson-1",
        lessonName: "Bài Đạo hàm",
        subjectId: "plat-math-11",
        subjectName: "Toán",
        subjectGradeLevel: "11",
        subjectStatus: "ACTIVE",
        source: "PLATFORM",
      },
      {
        id: "P2",
        name: "Vi phân cũ",
        status: "ARCHIVED",
        lessonId: "plat-lesson-1",
        lessonName: "Bài Đạo hàm",
        subjectId: "plat-math-11",
        subjectName: "Toán",
        subjectGradeLevel: "11",
        subjectStatus: "ACTIVE",
        source: "PLATFORM",
      },
    ],
    dependents: [],
  });
  panel();
  const prerequisitesList = await screen.findByRole("region", { name: "Cần học trước" });
  expect(within(prerequisitesList).getAllByText("Chương trình chuẩn")).toHaveLength(2);
  expect(within(prerequisitesList).getAllByText("Toán · Lớp 11")).toHaveLength(2);
  expect(screen.queryByText(/Môn khác/)).toBeNull();
  expect(screen.getByText("đã ẩn ở chương trình chuẩn")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Vi phân cũ" })).toBeNull();

  fireEvent.click(screen.getByRole("button", { name: "Đạo hàm" }));
  expect(openPlatform).toHaveBeenCalledWith(
    expect.objectContaining({ id: "P1", subjectId: "plat-math-11", source: "PLATFORM" }),
  );
  expect(navigate).not.toHaveBeenCalled();

  fireEvent.click(screen.getByRole("button", { name: "Xóa tiên quyết Vi phân cũ" }));
  await waitFor(() => expect(mocks.remove).toHaveBeenCalledWith("B", "P2"));
});

it("does not show an old workspace response after switching", async () => {
  let resolve: (value: Links) => void = () => {};
  mocks.get.mockImplementationOnce(
    () =>
      new Promise<Links>((done) => {
        resolve = done;
      }),
  );
  const view = panel();
  mocks.get.mockResolvedValue({ prerequisites: [], dependents: [] });
  view.rerender(
    <ConceptPrerequisites
      session={session}
      tenantId="other"
      target={defaultTarget}
      lessons={[{ id: "lesson", name: "Bài", concepts }]}
      lessonsSubjectId="subject"
      canAuthor={false}
      onNavigate={navigate}
      onClose={vi.fn()}
    />,
  );
  await screen.findAllByText("Chưa có quan hệ.");
  resolve(links);
  await waitFor(() => expect(screen.queryByText("đã ẩn")).toBeNull());
});
