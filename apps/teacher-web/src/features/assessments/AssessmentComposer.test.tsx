// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { Question } from "../questions/api";
import type { Assessment, AssessmentItems } from "./api";
import { AssessmentComposer } from "./AssessmentComposer";
const mocks = vi.hoisted(() => ({
  session: null as LoginSession | null,
  workspaceId: "workspace-a",
  items: vi.fn(),
  saveItems: vi.fn(),
  search: vi.fn(),
  options: vi.fn(),
}));
vi.mock("../questions/useConceptOptions", () => ({ useConceptOptions: mocks.options }));
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  assessmentApi: () => ({ items: mocks.items, saveItems: mocks.saveItems }),
}));
vi.mock("../questions/api", async (original) => ({
  ...(await original<typeof import("../questions/api")>()),
  searchQuestions: mocks.search,
}));
const question = (id: string): Question => ({
  id,
  version: 1,
  content: `Nội dung ${id}`,
  type: "SHORT_ANSWER",
  answerItems: [],
  shortAnswerMaxLength: 4,
  subject: "Toán",
  cognitiveLevel: "NHAN_BIET",
  expectedTimeSeconds: 60,
  concepts: [],
  exposure: "UNUSED",
  workspaceId: "workspace-a",
  authorId: "a",
  authorEmail: "teacher@example.test",
  shortAnswer: "2",
  gradingGuide: null,
  lifecycle: "READY",
  quality: "INSUFFICIENT_DATA",
  visibility: "PRIVATE",
  source: null,
  sourceDocument: null,
  sourceVersion: null,
  sourceExam: null,
  importBatch: null,
  sourcePage: null,
  statistics: {
    sampleSize: 0,
    correctCount: 0,
    correctRate: null,
    difficultyIndex: null,
    difficulty: "INSUFFICIENT_DATA",
    updatedAt: null,
  },
  createdAt: "2026-10-29T01:00:00Z",
  updatedAt: "2026-10-29T01:00:00Z",
});
const empty: AssessmentItems = {
  assessmentId: "assessment-a",
  itemsVersion: 3,
  itemCount: 0,
  totalPoints: 0,
  totalExpectedTimeSeconds: 0,
  items: [],
};
let container: HTMLDivElement, root: Root;
function permissions(values: string[]) {
  mocks.session = {
    accessToken: "test-token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "a",
      email: "teacher@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: mocks.workspaceId,
          workspaceName: "Test",
          workspaceType: "ORGANIZATION",
          roles: ["TEACHER"],
          permissions: values,
        },
      ],
    },
  };
}
async function render() {
  await act(async () =>
    root.render(
      <AssessmentComposer assessment={{ id: "assessment-a", status: "DRAFT" } as Assessment} />,
    ),
  );
}
async function searchReady() {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(310);
  });
}
async function click(text: string) {
  const element = Array.from(container.querySelectorAll("button")).find(
    (e) => e.textContent === text,
  );
  expect(element).toBeDefined();
  await act(async () => element!.click());
}
async function labelled(label: string) {
  await act(async () =>
    container.querySelector<HTMLButtonElement>(`[aria-label="${label}"]`)!.click(),
  );
}
beforeEach(() => {
  vi.clearAllMocks();
  mocks.workspaceId = "workspace-a";
  mocks.options.mockReturnValue({
    subjects: [{ id: "math", name: "Toán" }],
    selectedSubjectId: "math",
    loading: false,
    error: null,
    options: [
      {
        conceptId: "11111111-1111-4111-8111-111111111111",
        name: "Đạo hàm",
        chapterName: "Giải tích",
        lessonName: "Cực trị",
        subjectName: "Toán",
        source: "WORKSPACE",
      },
    ],
  });
  vi.useFakeTimers();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  permissions(["ASSESSMENT_MANAGE", "CONTENT_READ"]);
  mocks.items.mockResolvedValue(empty);
  mocks.search.mockResolvedValue({
    items: [question("a"), question("b")],
    page: 0,
    size: 20,
    totalItems: 2,
    totalPages: 1,
    hasNext: false,
  });
  mocks.saveItems.mockImplementation(async (_id, version, items) => ({
    ...empty,
    itemsVersion: version + 1,
    itemCount: items.length,
    totalPoints: items.reduce((s: number, i: { points: number }) => s + i.points, 0),
    items: items.map((item: { questionId: string }, i: number) => ({
      ...item,
      position: i + 1,
      eligibility: "ELIGIBLE",
      latestQuestionVersion: 1,
      question: null,
    })),
  }));
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});
describe("assessment composer", () => {
  it("filters by concept, clears it, and drops it when switching workspace", async () => {
    const conceptId = "11111111-1111-4111-8111-111111111111";
    await render();
    await searchReady();
    async function selectConcept() {
      await act(async () => {
        const select = Array.from(container.querySelectorAll("select")).find((element) =>
          element.parentElement?.textContent?.includes("Khái niệm lọc"),
        );
        if (!select) throw new Error("Thiếu ô lọc khái niệm.");
        select.value = conceptId;
        select.dispatchEvent(new Event("change", { bubbles: true }));
      });
      await searchReady();
    }
    await selectConcept();
    expect(mocks.search).toHaveBeenLastCalledWith(
      expect.any(String),
      mocks.session,
      "workspace-a",
      expect.objectContaining({ conceptId, lifecycle: "READY" }),
    );
    await click("Bỏ lọc khái niệm");
    await searchReady();
    expect(mocks.search.mock.calls.at(-1)?.[3]?.conceptId).toBeUndefined();
    await selectConcept();
    mocks.workspaceId = "workspace-b";
    permissions(["ASSESSMENT_MANAGE", "CONTENT_READ"]);
    await render();
    await searchReady();
    expect(mocks.search).toHaveBeenLastCalledWith(
      expect.any(String),
      mocks.session,
      "workspace-b",
      expect.objectContaining({ lifecycle: "READY" }),
    );
    expect(mocks.search.mock.calls.at(-1)?.[3]?.conceptId).toBeUndefined();
    expect(container.textContent).not.toContain("Đang lọc:");
  });
  it("adds, reorders, previews, removes and saves the ordered versioned payload", async () => {
    await render();
    expect(container.textContent).toContain("Chưa có câu hỏi trong đề");
    await searchReady();
    expect(mocks.search).toHaveBeenCalledWith(
      expect.any(String),
      mocks.session,
      "workspace-a",
      expect.objectContaining({ lifecycle: "READY" }),
    );
    await click("Thêm vào đề");
    await click("Thêm vào đề");
    expect(container.querySelector('[aria-live="polite"]')!.textContent).toContain(
      "2 câu · 2 điểm · ~2 phút",
    );
    await act(async () => {
      const input = container.querySelector<HTMLInputElement>('[aria-label="Điểm câu 1"]')!;
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(input, "2.5");
      input.dispatchEvent(new Event("input", { bubbles: true }));
    });
    expect(container.querySelector('[aria-live="polite"]')!.textContent).toContain("3,5 điểm");
    await labelled("Đưa câu 2 lên");
    expect(container.querySelector("ol li")!.textContent).toContain("Nội dung b");
    await labelled("Đưa câu 1 xuống");
    expect(container.querySelector("ol li")!.textContent).toContain("Nội dung a");
    await click("Xem trước đề");
    const preview = container.querySelector('[aria-label="Xem trước đề"]')!;
    const inputIds = Array.from(preview.querySelectorAll("input[id]"), (input) => input.id);
    expect(inputIds).toHaveLength(2);
    expect(new Set(inputIds).size).toBe(2);
    expect(preview.textContent!.indexOf("Nội dung a")).toBeLessThan(
      preview.textContent!.indexOf("Nội dung b"),
    );
    await labelled("Bỏ câu 1 khỏi đề");
    expect(container.querySelector('[aria-live="polite"]')!.textContent).toContain(
      "1 câu · 1 điểm",
    );
    await click("Lưu danh sách câu");
    expect(mocks.saveItems).toHaveBeenCalledWith("assessment-a", 3, [
      { questionId: "b", questionVersion: 1, points: 1 },
    ]);
    expect(container.textContent).toContain("Đã lưu 1 câu, tổng 1 điểm.");
  });
  it.each([422, 409, 403])("displays API error %i and preserves draft", async (status) => {
    mocks.saveItems.mockRejectedValue(
      new ApiError(status, {
        detail: "Lưu thất bại",
        errors: [
          {
            field: "/items/0/questionId",
            code: "ASSESSMENT_ITEM_NOT_READY",
            message: "Chỉ được thêm câu hỏi ở trạng thái Sẵn sàng.",
          },
        ],
      }),
    );
    await render();
    await searchReady();
    await click("Thêm vào đề");
    await click("Lưu danh sách câu");
    expect(container.querySelectorAll("ol li")).toHaveLength(1);
    if (status === 422)
      expect(container.querySelector('ol [role="alert"]')?.textContent).toContain("Sẵn sàng");
    if (status === 409) {
      expect(container.textContent).toContain("Tải lại đề");
      await click("Tải lại đề");
      expect(mocks.items).toHaveBeenCalledTimes(2);
    }
    if (status === 403) expect(container.textContent).toContain("Bạn không có quyền lưu");
  });
  it("renders reviewer read-only with preview and no picker actions", async () => {
    permissions(["ASSESSMENT_REVIEW", "CONTENT_READ"]);
    await render();
    await searchReady();
    expect(container.textContent).toContain("chỉ đọc");
    expect(mocks.search).not.toHaveBeenCalled();
    expect(container.textContent).not.toContain("Lưu danh sách câu");
    expect(container.textContent).not.toContain("Thêm vào đề");
    expect(container.textContent).toContain("Xem trước đề");
  });
  it("shows no CONTENT_READ, loading and retry states", async () => {
    permissions(["ASSESSMENT_MANAGE"]);
    let resolve!: (value: AssessmentItems) => void;
    mocks.items.mockReturnValueOnce(
      new Promise<AssessmentItems>((done) => {
        resolve = done;
      }),
    );
    await render();
    expect(container.textContent).toContain("Đang tải danh sách câu");
    await act(async () => resolve(empty));
    expect(container.textContent).toContain("Bạn không có quyền xem ngân hàng câu hỏi.");
    expect(mocks.search).not.toHaveBeenCalled();
  });
  it("retries loading errors and displays empty search", async () => {
    mocks.items.mockRejectedValueOnce(new Error("Không thể tải"));
    mocks.search.mockResolvedValue({ items: [], hasNext: false });
    await render();
    expect(container.textContent).toContain("Không thể tải");
    await click("Thử lại");
    await searchReady();
    expect(container.textContent).toContain("Không có câu Sẵn sàng phù hợp bộ lọc.");
  });
  it("searches approved shared questions without admitting draft/review states", async () => {
    await render();
    await searchReady();
    await act(async () => {
      const select = Array.from(container.querySelectorAll("select")).find((element) =>
        element.parentElement?.textContent?.includes("Trạng thái sử dụng"),
      )!;
      select.value = "APPROVED";
      select.dispatchEvent(new Event("change", { bubbles: true }));
    });
    await searchReady();
    expect(mocks.search).toHaveBeenLastCalledWith(
      expect.any(String),
      mocks.session,
      "workspace-a",
      expect.objectContaining({ lifecycle: "APPROVED" }),
    );
  });
  it("keeps published assessments read-only even for managers", async () => {
    await act(async () =>
      root.render(
        <AssessmentComposer
          assessment={{ id: "assessment-a", status: "PUBLISHED" } as Assessment}
        />,
      ),
    );
    await searchReady();
    expect(mocks.search).not.toHaveBeenCalled();
    expect(container.textContent).not.toContain("Lưu danh sách câu");
    expect(container.textContent).toContain("Xem trước đề");
  });
});
