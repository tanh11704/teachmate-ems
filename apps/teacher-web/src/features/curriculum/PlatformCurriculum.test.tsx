// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { PlatformSubject, PlatformTree } from "./api";
import { PlatformCurriculum } from "./PlatformCurriculum";

const mocks = vi.hoisted(() => ({ subjects: vi.fn(), tree: vi.fn() }));
vi.mock("./api", () => ({
  curriculumApi: () => ({ listPlatformSubjects: mocks.subjects, getPlatformTree: mocks.tree }),
}));

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const math: PlatformSubject = {
  id: "math",
  name: "Toán",
  gradeLevel: "Lớp 12",
  framework: "GDPT 2018",
  version: 3,
};
const biology: PlatformSubject = { ...math, id: "biology", name: "Sinh học" };
const concept = (id: string, name: string, description: string | null = null) => ({
  id,
  name,
  description,
  sortOrder: 0,
});
const mathTree: PlatformTree = {
  version: 3,
  subject: math,
  chapters: [
    {
      id: "c1",
      name: "Ứng dụng đạo hàm",
      sortOrder: 0,
      lessons: [
        { id: "b1", name: "Tính đơn điệu", sortOrder: 0, concepts: [concept("k1", "Cực trị")] },
        {
          id: "b2",
          name: "Giá trị lớn nhất",
          sortOrder: 1,
          concepts: [concept("k2", "Đạo hàm cấp hai", "Dùng để xét cực trị")],
        },
      ],
    },
    {
      id: "c2",
      name: "Nguyên hàm",
      sortOrder: 1,
      lessons: [
        { id: "b3", name: "Tích phân", sortOrder: 0, concepts: [concept("k3", "Diện tích")] },
      ],
    },
  ],
};

beforeEach(() => {
  vi.resetAllMocks();
  mocks.subjects.mockResolvedValue([math, biology]);
  mocks.tree.mockImplementation((id: string) =>
    Promise.resolve(id === "math" ? mathTree : { version: 3, subject: biology, chapters: [] }),
  );
});
afterEach(cleanup);

function show() {
  render(<PlatformCurriculum onCreateOwn={vi.fn()} session={session} tenantId="workspace-1" />);
}
function chapterButtons() {
  return within(screen.getByRole("list", { name: "Các chương của môn Toán" }))
    .getAllByRole("button", { name: /Chương/ })
    .map((button) => button.getAttribute("aria-expanded"));
}

it("shows the published outline read-only with its version and one open chapter", async () => {
  show();
  await screen.findByText("Phiên bản 3");
  expect(screen.getByText("2 chương · 3 bài học · 3 khái niệm")).toBeTruthy();
  expect(screen.getByText("Dùng để xét cực trị")).toBeTruthy();
  expect(chapterButtons()).toEqual(["true", "false"]);
  expect(document.getElementById("platform-chapter-c2")?.hidden).toBe(true);

  fireEvent.click(screen.getByRole("button", { name: /Chương 2/ }));
  expect(chapterButtons()).toEqual(["true", "true"]);
  fireEvent.click(screen.getByRole("button", { name: "Thu gọn tất cả" }));
  expect(chapterButtons()).toEqual(["false", "false"]);
  fireEvent.click(screen.getByRole("button", { name: "Mở tất cả" }));
  expect(chapterButtons()).toEqual(["true", "true"]);

  const labels = screen.getAllByRole("button").map((button) => button.textContent ?? "");
  expect(labels.filter((label) => /Sửa|Xóa môn|Thêm|Lưu/.test(label))).toEqual([]);
  expect(screen.queryAllByRole("textbox", { hidden: true })).toHaveLength(0);
});

it("finds concepts typed without accents and shows where they belong", async () => {
  show();
  const search = await screen.findByLabelText("Tìm bài học hoặc khái niệm");
  fireEvent.change(search, { target: { value: "dao ham" } });
  const results = screen.getByRole("list", { name: "Kết quả tìm kiếm" });
  expect(within(results).getByText("Đạo hàm cấp hai")).toBeTruthy();
  expect(within(results).getByText("Chương 1 › Bài 2. Giá trị lớn nhất")).toBeTruthy();
  expect(screen.getByText("Tìm thấy 1 khái niệm")).toBeTruthy();
  expect(screen.queryByRole("list", { name: "Các chương của môn Toán" })).toBeNull();

  fireEvent.change(search, { target: { value: "tich phan" } });
  const byLesson = screen.getByRole("list", { name: "Kết quả tìm kiếm" });
  expect(within(byLesson).getByText("Diện tích")).toBeTruthy();
  fireEvent.change(search, { target: { value: "hình học" } });
  expect(screen.getByText(/Không tìm thấy khái niệm nào khớp “hình học”/)).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Xóa tìm kiếm" }));
  expect(screen.getByRole("list", { name: "Các chương của môn Toán" })).toBeTruthy();
});

it("switches subject and recovers from a failed load with one button", async () => {
  mocks.tree.mockRejectedValueOnce(new Error("Mất kết nối mạng."));
  show();
  expect((await screen.findByRole("alert")).textContent).toContain("Mất kết nối mạng.");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  await screen.findByText("Phiên bản 3");

  const picker = screen.getByRole("group", { name: "Chọn môn học" });
  const choose = within(picker).getByRole("button", { name: /Sinh học/ });
  expect(choose.getAttribute("aria-pressed")).toBe("false");
  fireEvent.click(choose);
  await screen.findByText("Môn này chưa có chương nào.");
  expect(choose.getAttribute("aria-pressed")).toBe("true");
  expect(mocks.tree).toHaveBeenLastCalledWith("biology", expect.any(AbortSignal));
});

it("shows published prerequisites and dependents read-only in the outline and search results", async () => {
  const firstChapter = mathTree.chapters[0];
  const firstLesson = firstChapter.lessons[0];
  mocks.tree.mockResolvedValue({
    ...mathTree,
    chapters: [
      {
        ...firstChapter,
        lessons: [
          {
            ...firstLesson,
            concepts: [
              {
                ...firstLesson.concepts[0],
                prerequisites: [{ id: "k2", name: "Đạo hàm cấp hai" }],
                dependents: [{ id: "k3", name: "Diện tích" }],
              },
            ],
          },
          firstChapter.lessons[1],
        ],
      },
      mathTree.chapters[1],
    ],
  });
  show();
  const toggle = await screen.findByRole("button", { name: "Tiên quyết của Cực trị" });
  expect(toggle.getAttribute("aria-expanded")).toBe("false");
  fireEvent.click(toggle);
  expect(toggle.getAttribute("aria-expanded")).toBe("true");
  expect(
    within(screen.getByRole("region", { name: "Cần học trước" })).getByText("Đạo hàm cấp hai"),
  ).toBeTruthy();
  expect(
    within(screen.getByRole("region", { name: "Mở khóa" })).getByText("Diện tích"),
  ).toBeTruthy();
  expect(screen.queryByRole("button", { name: /Thêm|Gỡ/ })).toBeNull();

  fireEvent.change(screen.getByLabelText("Tìm bài học hoặc khái niệm"), {
    target: { value: "cuc tri" },
  });
  const results = screen.getByRole("list", { name: "Kết quả tìm kiếm" });
  fireEvent.click(within(results).getByRole("button", { name: "Tiên quyết của Cực trị" }));
  expect(within(results).getByText("Đạo hàm cấp hai")).toBeTruthy();
});

it("shows empty prerequisite lists when older snapshots have no edge data", async () => {
  show();
  fireEvent.click(await screen.findByRole("button", { name: "Tiên quyết của Cực trị" }));
  expect(screen.getByText("Không có khái niệm cần học trước.")).toBeTruthy();
  expect(screen.getByText("Không có khái niệm được mở khóa.")).toBeTruthy();
});

it("selects the focused subject and expands and focuses the focused concept", async () => {
  render(
    <PlatformCurriculum
      focus={{ subjectId: "math", conceptId: "k3" }}
      onCreateOwn={vi.fn()}
      session={session}
      tenantId="workspace-1"
    />,
  );
  const toggle = await screen.findByRole("button", { name: "Tiên quyết của Diện tích" });
  expect(chapterButtons()).toEqual(["false", "true"]);
  expect(toggle.getAttribute("aria-expanded")).toBe("true");
  await waitFor(() => expect(document.activeElement).toBe(toggle));
});
