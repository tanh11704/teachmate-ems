// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { QuestionBank } from "./QuestionBank";
import { QuestionUsageStatisticsPanel } from "./QuestionUsageStatisticsPanel";
import * as api from "./api";
import {
  questionInput,
  sameQuestionInput,
  questionFieldChanged,
  questionEditKeys,
  conceptValidationMessage,
} from "./questionForm";

const options = vi.hoisted(() => ({ read: vi.fn() }));
vi.mock("./useConceptOptions", () => ({ useConceptOptions: options.read }));

const context = vi.hoisted(() => ({
  session: {
    accessToken: "test-token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: { id: "author-1", email: "teacher@example.test", avatarUrl: "", memberships: [] },
  } satisfies LoginSession,
  workspace: {
    workspaceId: "workspace-1",
    workspaceName: "Lớp thử nghiệm",
    workspaceType: "PERSONAL",
    roles: ["TEACHER"],
  },
  canAuthor: true,
  canReview: false,
  canPublish: false,
}));
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: context.session }),
  useActiveWorkspace: () => ({ activeWorkspace: context.workspace }),
  hasPermission: (_session: LoginSession, permission: string) =>
    permission === "CONTENT_AUTHOR"
      ? context.canAuthor
      : permission === "CONTENT_REVIEW"
        ? context.canReview
        : permission === "CONTENT_PUBLISH"
          ? context.canPublish
          : true,
}));
vi.mock("./api", async (importOriginal) => ({
  ...(await importOriginal<typeof api>()),
  listQuestionImports: vi.fn(),
  getImportConceptSuggestions: vi.fn(),
  searchQuestions: vi.fn(),
  getQuestion: vi.fn(),
  createQuestion: vi.fn(),
  updateQuestion: vi.fn(),
  transitionQuestionLifecycle: vi.fn(),
  getQuestionAudit: vi.fn(),
  getQuestionRevision: vi.fn(),
  getQuestionUsageStatistics: vi.fn(),
  listQuestionHandoverTargets: vi.fn(),
  saveQuestionHandover: vi.fn(),
  deleteQuestion: vi.fn(),
}));
const question: api.Question = {
  id: "question-1",
  workspaceId: "workspace-1",
  authorId: "author-1",
  authorEmail: "teacher@example.test",
  content: "Nội dung ban đầu",
  type: "MULTIPLE_CHOICE",
  answerItems: ["A", "B", "C", "D"].map((itemKey, i) => ({
    itemKey: itemKey as api.AnswerItem["itemKey"],
    content: `Phương án ${itemKey}`,
    correct: i === 0,
  })),
  shortAnswer: null,
  shortAnswerMaxLength: null,
  gradingGuide: null,
  subject: "Toán",
  expectedTimeSeconds: 60,
  cognitiveLevel: "THONG_HIEU",
  lifecycle: "READY",
  quality: "INSUFFICIENT_DATA",
  exposure: "UNUSED",
  visibility: "PRIVATE",
  source: null,
  sourceDocument: null,
  sourceVersion: null,
  sourceExam: null,
  importBatch: null,
  sourcePage: null,
  version: 1,
  concepts: [],
  statistics: {
    sampleSize: 0,
    correctCount: 0,
    correctRate: null,
    difficultyIndex: null,
    difficulty: "INSUFFICIENT_DATA",
    updatedAt: null,
  },
  createdAt: "2026-10-19T00:00:00Z",
  updatedAt: "2026-10-19T00:00:00Z",
};
const latest = { ...question, version: 2, content: "Nội dung từ tab khác", subject: "Vật lý" };
const conflict = () =>
  new ApiError(409, { code: "QUESTION_VERSION_CONFLICT", detail: "Phiên bản đã thay đổi." });
const concept: api.QuestionConceptMapping = {
  conceptId: "concept-1",
  name: "Đạo hàm",
  subjectName: "Toán",
  chapterName: "Giải tích",
  lessonName: "Cực trị",
  source: "WORKSPACE",
  selectable: true,
  primary: true,
};
const secondConcept = { ...concept, conceptId: "concept-2", name: "Tích phân", primary: false };

beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.listQuestionImports).mockResolvedValue([]);
  vi.mocked(api.getImportConceptSuggestions).mockResolvedValue({
    modelVersion: "lexical-concept-v1",
    highConfidenceThreshold: 0.9,
    items: [],
  });
  context.workspace = {
    workspaceId: "workspace-1",
    workspaceName: "Lớp thử nghiệm",
    workspaceType: "PERSONAL",
    roles: ["TEACHER"],
  };
  options.read.mockReturnValue({
    subjects: [{ id: "math", name: "Toán" }],
    selectedSubjectId: "math",
    options: [concept, secondConcept],
    loading: false,
    error: null,
    empty: false,
    retry: vi.fn(),
  });
  HTMLElement.prototype.scrollIntoView = vi.fn();
  context.canAuthor = true;
  context.canReview = false;
  context.canPublish = false;
  window.history.replaceState(null, "", "/questions");
  vi.mocked(api.searchQuestions).mockResolvedValue({
    items: [question],
    page: 0,
    size: 20,
    totalItems: 1,
    totalPages: 1,
    hasNext: false,
  });
  vi.mocked(api.getQuestionAudit).mockResolvedValue([]);
  vi.mocked(api.getQuestionUsageStatistics).mockResolvedValue({
    usageCount: 0,
    exposureCount: 0,
    answeredCount: 0,
  });
  vi.mocked(api.getQuestion).mockResolvedValue(latest);
  vi.mocked(api.updateQuestion).mockResolvedValue({ ...latest, version: 3 });
  vi.mocked(api.transitionQuestionLifecycle).mockResolvedValue({
    ...latest,
    lifecycle: "ARCHIVED",
    version: 3,
  });
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});
async function detail() {
  const user = userEvent.setup();
  render(<QuestionBank />);
  const card = await screen.findByRole("button", { name: /Nội dung ban đầu/ });
  await user.click(card);
  return { user, card };
}
async function editor() {
  const result = await detail();
  await result.user.click(screen.getByRole("button", { name: "Chỉnh sửa" }));
  return result.user;
}
async function changeAndSave(user: ReturnType<typeof userEvent.setup>) {
  const input = screen.getByRole("textbox", { name: "Nội dung soạn thảo" });
  await user.clear(input);
  await user.type(input, "Bản đang sửa");
  await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
}

function listQuestion(value: api.Question) {
  vi.mocked(api.searchQuestions).mockResolvedValue({
    items: [value],
    page: 0,
    size: 20,
    totalItems: 1,
    totalPages: 1,
    hasNext: false,
  });
}

describe("organization question handover", () => {
  const shared = {
    ...question,
    visibility: "ORGANIZATION",
    lifecycle: "APPROVED",
    handoverEligible: true,
  } as const;

  it("filters the bank and transfers with a selected recipient and trimmed reason", async () => {
    context.workspace = {
      ...context.workspace,
      workspaceType: "ORGANIZATION",
      roles: ["ORG_OWNER"],
    };
    context.canReview = true;
    listQuestion(shared);
    let resolveRecipients!: (recipients: api.QuestionHandoverTarget[]) => void;
    vi.mocked(api.listQuestionHandoverTargets).mockReturnValue(
      new Promise((resolve) => {
        resolveRecipients = resolve;
      }),
    );
    let resolveTransfer!: (saved: api.Question) => void;
    vi.mocked(api.saveQuestionHandover).mockReturnValue(
      new Promise((resolve) => {
        resolveTransfer = resolve;
      }),
    );
    const user = userEvent.setup();
    render(<QuestionBank />);
    await user.click(screen.getByRole("button", { name: "Câu hỏi cần bàn giao" }));
    expect(api.searchQuestions).toHaveBeenLastCalledWith(
      expect.any(String),
      context.session,
      "workspace-1",
      expect.objectContaining({ handoverOnly: true, page: 0 }),
    );
    await user.click(await screen.findByRole("button", { name: /Nội dung ban đầu/ }));
    expect(screen.queryByRole("button", { name: "Lưu trữ" })).toBeNull();
    await user.click(screen.getByRole("button", { name: "Bàn giao quyền sửa" }));
    expect(screen.getByText("Đang tải danh sách người nhận…")).toBeTruthy();
    expect(
      screen.getByRole<HTMLButtonElement>("button", { name: "Xác nhận bàn giao" }).disabled,
    ).toBe(true);
    await act(async () =>
      resolveRecipients([
        { accountId: "new-author", displayName: "Giáo viên mới", email: "new@example.test" },
      ]),
    );
    await user.selectOptions(screen.getByLabelText("Người nhận bàn giao"), "new-author");
    await user.type(screen.getByLabelText("Lý do"), "  Bàn giao học kỳ hai  ");
    await user.click(screen.getByRole("button", { name: "Xác nhận bàn giao" }));
    expect(screen.getByRole<HTMLButtonElement>("button", { name: "Đang xử lý…" }).disabled).toBe(
      true,
    );
    expect(api.saveQuestionHandover).toHaveBeenCalledWith(
      expect.any(String),
      context.session,
      "workspace-1",
      question.id,
      {
        action: "transfer",
        reason: "Bàn giao học kỳ hai",
        expectedVersion: 1,
        newAuthorAccountId: "new-author",
      },
    );
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      totalItems: 0,
      totalPages: 0,
      hasNext: false,
    });
    await act(async () =>
      resolveTransfer({ ...shared, authorId: "new-author", version: 2, handoverEligible: false }),
    );
    expect(await screen.findByText("Đã bàn giao quyền sửa câu hỏi.")).toBeTruthy();
    expect(screen.getByRole("dialog", { name: "Chi tiết câu hỏi" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Bàn giao quyền sửa" })).toBeNull();
  });

  it("shows an archive conflict and refreshes eligibility without resubmitting", async () => {
    context.workspace = {
      ...context.workspace,
      workspaceType: "ORGANIZATION",
      roles: ["ORG_MANAGER"],
    };
    context.canReview = true;
    listQuestion(shared);
    vi.mocked(api.saveQuestionHandover).mockRejectedValue(
      new ApiError(409, {
        code: "QUESTION_AUTHOR_STILL_ACTIVE",
        detail: "Tác giả đã hoạt động trở lại.",
      }),
    );
    vi.mocked(api.getQuestion).mockResolvedValue({ ...shared, handoverEligible: false });
    const { user } = await detail();
    await user.click(screen.getByRole("button", { name: "Lưu trữ thay tác giả" }));
    await user.type(screen.getByLabelText("Lý do"), "Câu đã cũ");
    await user.click(screen.getByRole("button", { name: "Xác nhận lưu trữ" }));
    expect(await screen.findByRole("alert")).toHaveProperty(
      "textContent",
      "Tác giả đã hoạt động trở lại.",
    );
    expect(api.saveQuestionHandover).toHaveBeenCalledWith(
      expect.any(String),
      context.session,
      "workspace-1",
      question.id,
      {
        action: "archive",
        reason: "Câu đã cũ",
        expectedVersion: 1,
      },
    );
    listQuestion({ ...shared, handoverEligible: false });
    await user.click(screen.getByRole("button", { name: "Tải lại câu hỏi" }));
    await waitFor(() =>
      expect(screen.queryByRole("button", { name: "Lưu trữ thay tác giả" })).toBeNull(),
    );
    expect(api.saveQuestionHandover).toHaveBeenCalledTimes(1);
  });

  it("hides all handover controls for a reviewer", async () => {
    context.workspace = {
      ...context.workspace,
      workspaceType: "ORGANIZATION",
      roles: ["REVIEWER"],
    };
    context.canReview = true;
    listQuestion(shared);
    await detail();
    expect(screen.queryByRole("button", { name: "Câu hỏi cần bàn giao" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Bàn giao quyền sửa" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Lưu trữ thay tác giả" })).toBeNull();
  });
});

const selectedConcepts = () => within(screen.getByRole("list", { name: "Khái niệm đã chọn" }));

describe("concept question filter", () => {
  const id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  it.each([true, false])(
    "loads a shareable URL and resolves the label from results: named=%s",
    async (named) => {
      window.history.replaceState(
        null,
        "",
        `/questions?conceptId=${named ? id.toUpperCase() : id}`,
      );
      if (named) listQuestion({ ...question, conceptMappings: [{ ...concept, conceptId: id }] });
      render(<QuestionBank />);
      await screen.findByText(`Đang lọc: ${named ? "Đạo hàm" : "Khái niệm đã chọn"}`);
      expect(api.searchQuestions).toHaveBeenCalledWith(
        expect.any(String),
        context.session,
        "workspace-1",
        expect.objectContaining({ conceptId: id }),
      );
      expect(window.location.search).toContain(`conceptId=${id}`);
      expect(screen.getByRole("group", { name: "Lọc theo khái niệm" }).textContent).not.toContain(
        id,
      );
    },
  );
  it.each(["conceptId=not-a-uuid", "concept=Đạo%20hàm"])(
    "ignores invalid or deprecated URL filters: %s",
    async (query) => {
      window.history.replaceState(null, "", `/questions?${query}`);
      render(<QuestionBank />);
      await screen.findByRole("button", { name: /Nội dung ban đầu/ });
      expect(vi.mocked(api.searchQuestions).mock.calls[0][3]?.conceptId).toBeUndefined();
      expect(vi.mocked(api.searchQuestions).mock.calls[0][3]).not.toHaveProperty("concept");
      expect(window.location.search).toBe("");
    },
  );
  it("finds by unaccented text, applies one concept and clears it", async () => {
    options.read.mockReturnValue({
      subjects: [{ id: "math", name: "Toán" }],
      selectedSubjectId: "math",
      options: [{ ...concept, conceptId: id }],
      loading: false,
      error: null,
    });
    const user = userEvent.setup();
    render(<QuestionBank />);
    await screen.findByRole("button", { name: /Nội dung ban đầu/ });
    await user.click(screen.getByText("Bộ lọc nâng cao"));
    await user.selectOptions(screen.getByLabelText("Nguồn khái niệm"), "PLATFORM");
    expect(options.read).toHaveBeenLastCalledWith(context.session, "workspace-1", "PLATFORM", "");
    await user.selectOptions(screen.getByLabelText("Môn trong chương trình"), "math");
    expect(options.read).toHaveBeenLastCalledWith(
      context.session,
      "workspace-1",
      "PLATFORM",
      "math",
    );
    await user.type(screen.getByLabelText("Tìm khái niệm để lọc"), "DAO HAM");
    await user.selectOptions(screen.getByLabelText("Khái niệm lọc"), id);
    await screen.findByText("Đang lọc: Đạo hàm");
    expect(vi.mocked(api.searchQuestions).mock.calls.at(-1)?.[3]?.conceptId).toBe(id);
    await user.click(screen.getByRole("button", { name: "Bỏ lọc khái niệm" }));
    await waitFor(() => expect(window.location.search).toBe(""));
    expect(vi.mocked(api.searchQuestions).mock.calls.at(-1)?.[3]?.conceptId).toBeUndefined();
  });
  it("shows a clear empty result and allows clearing the concept", async () => {
    window.history.replaceState(null, "", `/questions?conceptId=${id}`);
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      totalItems: 0,
      totalPages: 0,
      hasNext: false,
    });
    const user = userEvent.setup();
    render(<QuestionBank />);
    await screen.findByText(/Không có câu hỏi thuộc khái niệm đã chọn/);
    await user.click(screen.getByRole("button", { name: "Bỏ lọc khái niệm" }));
    await screen.findByText("Chưa có câu hỏi phù hợp với bộ lọc.");
  });
  it("drops the previous workspace filter and ignores its late response", async () => {
    window.history.replaceState(null, "", `/questions?conceptId=${id}`);
    let resolveLate!: (page: api.QuestionPage) => void;
    vi.mocked(api.searchQuestions).mockReturnValueOnce(
      new Promise((resolve) => {
        resolveLate = resolve;
      }),
    );
    const view = render(<QuestionBank />);
    context.workspace = {
      ...context.workspace,
      workspaceId: "workspace-2",
      workspaceName: "Không gian mới",
    };
    view.rerender(<QuestionBank />);
    await screen.findByRole("button", { name: /Nội dung ban đầu/ });
    expect(vi.mocked(api.searchQuestions).mock.calls.at(-1)?.[2]).toBe("workspace-2");
    expect(vi.mocked(api.searchQuestions).mock.calls.at(-1)?.[3]?.conceptId).toBeUndefined();
    await act(async () =>
      resolveLate({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0, hasNext: false }),
    );
    expect(window.location.search).toBe("");
    expect(screen.queryByText(/Đang lọc:/)).toBeNull();
    expect(screen.getByRole("button", { name: /Nội dung ban đầu/ })).toBeTruthy();
  });
  it.each(["loading", "subjects", "concepts", "retry", "forbidden"])(
    "handles concept browsing state: %s",
    async (mode) => {
      const retry = vi.fn();
      options.read.mockReturnValue({
        subjects: mode === "subjects" ? [] : [{ id: "math", name: "Toán" }],
        selectedSubjectId: "math",
        options: [],
        loading: mode === "loading",
        retry,
        error: ["retry", "forbidden"].includes(mode)
          ? { message: "Không thể tải chương trình.", canRetry: mode === "retry" }
          : null,
      });
      const user = userEvent.setup();
      render(<QuestionBank />);
      await screen.findByRole("button", { name: /Nội dung ban đầu/ });
      await user.click(screen.getByText("Bộ lọc nâng cao"));
      if (mode === "loading") expect(screen.getByText("Đang tải khái niệm để lọc…")).toBeTruthy();
      if (mode === "subjects")
        expect(screen.getByText(/Chưa có môn. Hãy vào mục Chương trình/)).toBeTruthy();
      if (mode === "concepts") expect(screen.getByText("Môn này chưa có khái niệm.")).toBeTruthy();
      if (mode === "forbidden")
        expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
      if (mode === "retry") {
        await user.click(screen.getByRole("button", { name: "Thử lại" }));
        expect(retry).toHaveBeenCalledOnce();
      }
    },
  );
});

describe("question concept presentation and validation", () => {
  it("renders primary first, archived and missing labels, paths and legacy tags", async () => {
    listQuestion({
      ...question,
      concepts: ["Di sản"],
      conceptMappings: [
        secondConcept,
        concept,
        {
          ...concept,
          conceptId: "hidden",
          primary: false,
          selectable: false,
          name: null,
          subjectName: null,
          chapterName: null,
          lessonName: null,
        },
      ],
    });
    const { card } = await detail();
    expect(card.textContent?.indexOf("Đạo hàm (chính)")).toBeLessThan(
      card.textContent?.indexOf("Tích phân") ?? -1,
    );
    const modal = within(screen.getByRole("dialog", { name: "Chi tiết câu hỏi" }));
    for (const view of [within(card), modal]) {
      expect(view.getByText("Đạo hàm (chính)")).toBeTruthy();
      expect(view.getByText(/Khái niệm không còn hiển thị — Đã ẩn/)).toBeTruthy();
      expect(view.getByText(/Tag cũ: Di sản/)).toBeTruthy();
    }
    expect(modal.getAllByText("Toán › Giải tích › Cực trị")).toHaveLength(2);
    expect(modal.getByText(Array(3).fill("Khái niệm không còn hiển thị").join(" › "))).toBeTruthy();
  });
  it.each([false, true])("renders empty or legacy-only questions: legacy=%s", async (legacy) => {
    listQuestion({ ...question, concepts: legacy ? ["Di sản"] : [] });
    const { card } = await detail();
    const text = legacy ? "Tag cũ: Di sản" : "Chưa gắn khái niệm";
    expect(within(card).getByText(text)).toBeTruthy();
    expect(within(screen.getByRole("dialog")).getByText(text)).toBeTruthy();
  });
  it("compares selection as a set plus primary and treats removing then reselecting as unchanged", async () => {
    const value = {
      ...question,
      conceptMappings: [
        { ...concept, primary: false },
        { ...secondConcept, primary: true },
      ],
    };
    const base = questionInput(value);
    const reordered = { ...base, conceptIds: [...(base.conceptIds ?? [])].reverse() };
    expect(sameQuestionInput(base, reordered)).toBe(true);
    expect(questionFieldChanged(base, reordered, "conceptSelection")).toBe(false);
    expect(sameQuestionInput(base, { ...reordered, primaryConceptId: "concept-1" })).toBe(false);
    expect(
      questionFieldChanged(base, { ...reordered, primaryConceptId: null }, "conceptSelection"),
    ).toBe(true);
    expect(questionEditKeys(base)).not.toContain("concepts");
    listQuestion(value);
    const user = await editor();
    await user.click(selectedConcepts().getByRole("button", { name: "Gỡ Đạo hàm" }));
    await user.click(screen.getByRole("checkbox", { name: "Đạo hàm" }));
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await screen.findByText(/Không có thay đổi/);
    expect(api.updateQuestion).not.toHaveBeenCalled();
  });
  it("omits the legacy concept field from the copyable draft", async () => {
    listQuestion({ ...question, conceptMappings: [concept] });
    vi.mocked(api.updateQuestion).mockRejectedValue(
      new ApiError(403, { detail: "Không có quyền." }),
    );
    const user = await editor();
    await changeAndSave(user);
    const text = await screen.findByRole("textbox", { name: "Bản nháp để sao chép" });
    expect(text instanceof HTMLTextAreaElement && text.value).toContain(
      "Khái niệm trong chương trình: Đạo hàm (chính)",
    );
    expect(text instanceof HTMLTextAreaElement && text.value).not.toMatch(/(^|\n)Khái niệm:/);
  });
  it.each([
    ["/conceptIds/1", "Tích phân"],
    ["/primaryConceptId", "Khái niệm chính"],
    ["/concepts", "tag cũ"],
    ["/conceptIds/99", "Khái niệm không còn chọn được."],
    ["/conceptIds/-1", "Khái niệm không còn chọn được."],
  ])("explains %s safely at the picker and retains selection", async (field, message) => {
    listQuestion({ ...question, conceptMappings: [concept] });
    vi.mocked(api.updateQuestion).mockRejectedValueOnce(
      new ApiError(422, {
        code: "QUESTION_CONCEPT_INVALID",
        errors: [{ field, code: "INVALID", message: "Không hợp lệ." }],
      }),
    );
    const user = await editor();
    await user.click(screen.getByRole("checkbox", { name: "Tích phân" }));
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    const alert = await within(
      screen.getByRole("group", { name: "Khái niệm trong chương trình" }),
    ).findByRole("alert");
    expect(alert.textContent).toContain(message);
    expect(alert.textContent).not.toContain(field);
    expect(selectedConcepts().getAllByRole("listitem")).toHaveLength(2);
    expect(selectedConcepts().getByText("Đạo hàm — Khái niệm chính")).toBeTruthy();
    if (field === "/conceptIds/1") {
      await user.click(selectedConcepts().getByRole("button", { name: "Gỡ Tích phân" }));
      fireEvent.change(screen.getByRole("textbox", { name: "Nội dung soạn thảo" }), {
        target: { value: "Đã sửa" },
      });
      await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
      await screen.findByText("Đã lưu câu hỏi v3.");
      expect(vi.mocked(api.updateQuestion).mock.calls[1][4].conceptIds).toEqual(["concept-1"]);
    }
  });
  it("uses a generic message when the submitted concept has no label", () => {
    const message = conceptValidationMessage(
      {
        input: questionInput({ ...question, conceptMappings: [concept] }),
        concepts: [{ ...concept, name: null }],
      },
      [{ field: "/conceptIds/0", code: "INVALID", message: "Không hợp lệ." }],
    );
    expect(message).toBe("Khái niệm không còn chọn được. Vui lòng kiểm tra và chọn lại.");
  });
  it("reports multiple names in submitted order rather than label order", () => {
    const message = conceptValidationMessage(
      {
        input: { ...questionInput(question), conceptIds: ["concept-2", "concept-1"] },
        concepts: [concept, secondConcept],
      },
      [0, 1].map((index) => ({
        field: `/conceptIds/${index}`,
        code: "INVALID",
        message: "Không hợp lệ.",
      })),
    );
    expect(message).toContain("“Tích phân”");
    expect(message).toContain("“Đạo hàm”");
    expect(message.indexOf("Tích phân")).toBeLessThan(message.indexOf("Đạo hàm"));
  });
  it("shows both subject and concept metadata errors", async () => {
    listQuestion({ ...question, concepts: ["Di sản"] });
    vi.mocked(api.updateQuestion).mockRejectedValue(
      new ApiError(422, {
        code: "QUESTION_METADATA_INCOMPLETE",
        errors: [
          { field: "/subject", code: "REQUIRED", message: "Cần chọn môn học." },
          { field: "/concepts", code: "REQUIRED", message: "Thiếu khái niệm." },
        ],
      }),
    );
    const user = await editor();
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await waitFor(() => expect(screen.getAllByRole("alert")).toHaveLength(2));
    expect(screen.getByText("Cần chọn môn học.")).toBeTruthy();
    expect(
      within(screen.getByRole("group", { name: "Khái niệm trong chương trình" })).getByRole("alert")
        .textContent,
    ).toContain("Cần chọn ít nhất một khái niệm");
  });
});

describe("question curriculum mapping", () => {
  it.each(["mapping", "legacy"])("opens a %s question without marking it dirty", async (mode) => {
    listQuestion({
      ...question,
      conceptMappings: mode === "mapping" ? [concept] : [],
      concepts: mode === "legacy" ? ["Tag trước đây"] : [],
    });
    const user = await editor();
    if (mode === "mapping")
      expect(selectedConcepts().getByText(/Đạo hàm — Khái niệm chính/)).toBeTruthy();
    else {
      expect(within(screen.getByRole("dialog")).getByText("Tag cũ: Tag trước đây")).toBeTruthy();
      expect(screen.getByText(/Các tag này sẽ được gỡ khi lưu/)).toBeTruthy();
      expect(document.querySelector('input[name="concepts"]')).toBeNull();
    }
    await user.click(screen.getByRole("button", { name: "Hủy" }));
    expect(screen.queryByText("Bỏ thay đổi chưa lưu?")).toBeNull();
    expect(api.updateQuestion).not.toHaveBeenCalled();
  });
  it.each(["selection", "primary"])("marks a change to %s dirty", async (mode) => {
    listQuestion({ ...question, conceptMappings: [concept] });
    const user = await editor();
    if (mode === "selection") await user.click(screen.getByRole("checkbox", { name: "Tích phân" }));
    else
      await user.click(
        selectedConcepts().getByRole("button", { name: "Bỏ khái niệm chính: Đạo hàm" }),
      );
    await user.click(screen.getByRole("button", { name: "Hủy" }));
    expect(screen.getByText("Bỏ thay đổi chưa lưu?")).toBeTruthy();
  });
  it.each([false, true])(
    "creates with explicit mapping fields and no label metadata: selected=%s",
    async (selected) => {
      vi.mocked(api.createQuestion).mockResolvedValue({ ...question, conceptMappings: [concept] });
      const user = userEvent.setup();
      render(<QuestionBank />);
      await screen.findByRole("button", { name: /Nội dung ban đầu/ });
      await user.click(screen.getByRole("button", { name: "Tạo câu hỏi" }));
      fireEvent.change(screen.getByRole("textbox", { name: "Nội dung soạn thảo" }), {
        target: { value: "Câu mới" },
      });
      fireEvent.change(screen.getByPlaceholderText("Toán, Ngữ văn, Vật lý..."), {
        target: { value: "Toán" },
      });
      for (const key of ["A", "B", "C", "D"])
        fireEvent.change(screen.getByPlaceholderText(`Phương án ${key}`), {
          target: { value: key },
        });
      if (selected) {
        await user.click(screen.getByRole("checkbox", { name: "Đạo hàm" }));
        await user.click(
          selectedConcepts().getByRole("button", { name: "Đặt làm khái niệm chính: Đạo hàm" }),
        );
      }
      await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
      await waitFor(() => expect(api.createQuestion).toHaveBeenCalledOnce());
      const payload = vi.mocked(api.createQuestion).mock.calls[0][3];
      expect(payload).toMatchObject({
        conceptIds: selected ? ["concept-1"] : [],
        primaryConceptId: selected ? "concept-1" : null,
        concepts: [],
      });
      expect(payload).not.toHaveProperty("conceptMappings");
      expect(payload).not.toHaveProperty("input");
    },
  );
  it("saves an unchanged legacy DRAFT to remove tags and clears the warning on reopening", async () => {
    listQuestion({ ...question, lifecycle: "DRAFT", concepts: ["Tag trước đây"] });
    const saved = { ...question, lifecycle: "DRAFT" as const, version: 2, conceptMappings: [] };
    vi.mocked(api.updateQuestion).mockImplementation(async () => {
      listQuestion(saved);
      return saved;
    });
    const user = await editor();
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await screen.findByText("Đã lưu câu hỏi v2.");
    expect(vi.mocked(api.updateQuestion).mock.calls[0][4]).toMatchObject({
      conceptIds: [],
      primaryConceptId: null,
      concepts: [],
    });
    await user.click(screen.getByRole("button", { name: "Chỉnh sửa" }));
    expect(screen.queryByText(/Các tag này sẽ được gỡ khi lưu/)).toBeNull();
  });
  it.each<api.QuestionLifecycle>(["READY", "REVIEW", "APPROVED"])(
    "warns a legacy %s before saving and shows the backend field error without losing the draft",
    async (lifecycle) => {
      listQuestion({ ...question, lifecycle, concepts: ["Tag trước đây"] });
      vi.mocked(api.updateQuestion).mockRejectedValue(
        new ApiError(422, {
          code: "QUESTION_METADATA_INCOMPLETE",
          detail: "Thiếu khái niệm.",
          errors: [{ field: "/concepts", code: "REQUIRED", message: "Thiếu khái niệm." }],
        }),
      );
      const user = await editor();
      expect(screen.getByText(/Câu hỏi này cần chọn ít nhất một khái niệm/)).toBeTruthy();
      await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
      const alert = await within(
        screen.getByRole("group", { name: "Khái niệm trong chương trình" }),
      ).findByRole("alert");
      expect(alert.textContent).toContain(
        "Cần chọn ít nhất một khái niệm trong chương trình để lưu.",
      );
      const content = screen.getByRole("textbox", { name: "Nội dung soạn thảo" });
      expect(content instanceof HTMLTextAreaElement && content.value).toBe(question.content);
      expect(within(screen.getByRole("dialog")).getByText("Tag cũ: Tag trước đây")).toBeTruthy();
      expect(screen.getByText("Chưa chọn khái niệm.")).toBeTruthy();
      expect(api.updateQuestion).toHaveBeenCalledOnce();
    },
  );
  it.each(["unchanged", "primary", "selection"])(
    "merges the complete concept group and labels from the correct side: %s",
    async (mode) => {
      const local = mode !== "unchanged";
      listQuestion({ ...question, conceptMappings: [concept] });
      const remote = {
        ...latest,
        conceptMappings: [{ ...concept, conceptId: "remote-id", name: "Khái niệm mới nhất" }],
      };
      vi.mocked(api.getQuestion).mockResolvedValue(remote);
      vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
      const user = await editor();
      if (mode === "selection") {
        await user.click(screen.getByRole("checkbox", { name: "Tích phân" }));
      } else if (mode === "primary") {
        await user.click(
          selectedConcepts().getByRole("button", { name: "Bỏ khái niệm chính: Đạo hàm" }),
        );
      }
      await changeAndSave(user);
      await user.click(await screen.findByText("Xem khác biệt rồi sửa lại"));
      expect(
        screen.getByText(
          local
            ? "Khái niệm trong chương trình · Cả hai sửa"
            : "Khái niệm trong chương trình · Người khác sửa",
        ),
      ).toBeTruthy();
      expect(
        within(screen.getByRole("dialog")).getByText("Khái niệm mới nhất (chính)"),
      ).toBeTruthy();
      expect(screen.getByRole("dialog").textContent).not.toContain("remote-id");
      await user.click(screen.getByRole("button", { name: "Áp dụng bản nháp lên v2" }));
      expect(
        selectedConcepts().getByText(
          mode === "primary"
            ? "Đạo hàm"
            : local
              ? "Đạo hàm — Khái niệm chính"
              : "Khái niệm mới nhất — Khái niệm chính",
        ),
      ).toBeTruthy();
      await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
      await waitFor(() => expect(api.updateQuestion).toHaveBeenCalledTimes(2));
      expect(vi.mocked(api.updateQuestion).mock.calls[1][4]).toEqual({
        ...questionInput(remote),
        content: "Bản đang sửa",
        conceptIds:
          mode === "primary" ? ["concept-1"] : local ? ["concept-1", "concept-2"] : ["remote-id"],
        primaryConceptId: mode === "primary" ? null : local ? "concept-1" : "remote-id",
      });
    },
  );
  it("keeps selection and primary when QUESTION_CONCEPT_INVALID is returned", async () => {
    listQuestion({ ...question, conceptMappings: [concept] });
    vi.mocked(api.updateQuestion).mockRejectedValue(
      new ApiError(422, {
        code: "QUESTION_CONCEPT_INVALID",
        detail: "Khái niệm không còn chọn được.",
      }),
    );
    const user = await editor();
    await user.click(screen.getByRole("checkbox", { name: "Tích phân" }));
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    expect((await screen.findByRole("alert")).textContent).toContain(
      "Khái niệm không còn chọn được.",
    );
    expect(selectedConcepts().getByText("Đạo hàm — Khái niệm chính")).toBeTruthy();
    expect(selectedConcepts().getByText("Tích phân")).toBeTruthy();
  });
});

// These flows drive many user-event keystrokes through the full editor; each takes 1–2 s alone
// but exceeded Vitest's 5 s default when the whole monorepo suite ran in parallel (make check).
describe("teacher question version flows", { timeout: 20_000 }, () => {
  it("shows validation errors inside the editor and retains the draft", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValue(
      new ApiError(422, { code: "VALIDATION_ERROR", detail: "Đáp án chưa hợp lệ." }),
    );
    const user = await editor();
    await changeAndSave(user);
    const modal = screen.getByRole("dialog");
    expect((await within(modal).findByRole("alert")).textContent).toContain("Đáp án chưa hợp lệ");
    expect(
      (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
    ).toBe("Bản đang sửa");
  });
  it("fetches the latest version on conflict, preserves draft and requires an explicit choice", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
    const user = await editor();
    await changeAndSave(user);
    expect((await screen.findByRole("alert")).textContent).toContain("(v2)");
    expect(api.getQuestion).toHaveBeenCalledWith(
      expect.any(String),
      context.session,
      "workspace-1",
      "question-1",
    );
    expect(
      (screen.getByRole("button", { name: "Lưu câu hỏi" }) as HTMLButtonElement).disabled,
    ).toBe(true);
    expect(
      (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
    ).toBe("Bản đang sửa");
    await user.click(screen.getByText("Xem khác biệt rồi sửa lại"));
    expect(within(screen.getByRole("dialog")).getByText("Nội dung từ tab khác")).toBeTruthy();
    expect(screen.getByText("Nội dung · Cả hai sửa")).toBeTruthy();
    expect(screen.getByText("Môn học · Người khác sửa")).toBeTruthy();
    await user.click(screen.getByRole("button", { name: "Áp dụng bản nháp lên v2" }));
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await waitFor(() => expect(api.updateQuestion).toHaveBeenCalledTimes(2));
    expect(vi.mocked(api.updateQuestion).mock.calls[1][4]).toMatchObject({
      content: "Bản đang sửa",
      subject: "Vật lý",
      expectedVersion: 2,
    });
  });
  it("can discard the draft and load the latest editor values", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
    const user = await editor();
    await changeAndSave(user);
    await user.click(await screen.findByRole("button", { name: /Tải bản mới nhất/ }));
    expect(
      (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
    ).toBe(latest.content);
    expect(
      (
        within(screen.getByRole("dialog")).getByRole("textbox", {
          name: /Môn học/,
        }) as HTMLInputElement
      ).value,
    ).toBe(latest.subject);
    expect(screen.getByText(/Lưu sẽ tạo v3/)).toBeTruthy();
  });
  it("reopening the editor after conflict uses the refreshed version", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
    const user = await editor();
    await changeAndSave(user);
    await screen.findByRole("button", { name: /Tải bản mới nhất/ });
    await user.click(screen.getByRole("button", { name: "Hủy" }));
    await user.click(screen.getByRole("button", { name: "Bỏ thay đổi" }));
    await user.click(screen.getByRole("button", { name: "Chỉnh sửa" }));
    expect(
      (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
    ).toBe(latest.content);
    await changeAndSave(user);
    expect(vi.mocked(api.updateQuestion).mock.calls[1][4].expectedVersion).toBe(2);
  });
  it("allows retrying a failed conflict refresh without losing the draft", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
    vi.mocked(api.getQuestion).mockRejectedValueOnce(new ApiError(0, { code: "NETWORK_ERROR" }));
    const user = await editor();
    await changeAndSave(user);
    await user.click(await screen.findByRole("button", { name: "Thử tải lại bản mới nhất" }));
    await screen.findByRole("button", { name: /Tải bản mới nhất/ });
    expect(
      (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
    ).toBe("Bản đang sửa");
  });
  it.each(["MULTIPLE_CHOICE", "TRUE_FALSE", "SHORT_ANSWER", "ESSAY"] as const)(
    "does not send an update for an unchanged %s form",
    async (type) => {
      const typedQuestion = {
        ...question,
        type,
        answerItems: type === "SHORT_ANSWER" || type === "ESSAY" ? [] : question.answerItems,
        shortAnswer: type === "SHORT_ANSWER" ? "1,5" : null,
        shortAnswerMaxLength: type === "SHORT_ANSWER" ? 4 : null,
        gradingGuide: type === "ESSAY" ? "Hướng dẫn chấm" : null,
      };
      vi.mocked(api.searchQuestions).mockResolvedValue({
        items: [typedQuestion],
        page: 0,
        size: 20,
        totalItems: 1,
        totalPages: 1,
        hasNext: false,
      });
      const user = await editor();
      expect(screen.getByText(/Lưu sẽ tạo v2.*Đề đã phát hành/)).toBeTruthy();
      await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
      expect(api.updateQuestion).not.toHaveBeenCalled();
      expect(within(screen.getByRole("dialog")).getByText(/Không có thay đổi/)).toBeTruthy();
    },
  );
  it.each([
    [404, "Phiên bản này không khả dụng với bạn."],
    [0, "Không thể kết nối, vui lòng thử lại."],
  ])("shows a specific revision error for status %s", async (status, message) => {
    vi.mocked(api.getQuestionAudit).mockResolvedValue([
      {
        ...questionInput(question),
        actorId: "author-1",
        action: "CREATED",
        version: 1,
        occurredAt: question.createdAt,
      } as api.QuestionAuditEntry,
    ]);
    vi.mocked(api.getQuestionRevision).mockRejectedValue(new ApiError(status, {}));
    const { user } = await detail();
    await user.click(await screen.findByRole("button", { name: "Xem v1" }));
    expect(await screen.findByText(message)).toBeTruthy();
    await user.click(screen.getByRole("button", { name: "Xem v1" }));
    await waitFor(() => expect(api.getQuestionRevision).toHaveBeenCalledTimes(2));
  });
  it("renders the selected revision inline with Markdown, LaTeX and metadata", async () => {
    vi.mocked(api.getQuestionAudit).mockResolvedValue([
      {
        ...questionInput(question),
        actorId: "author-1",
        action: "CREATED",
        version: 1,
        occurredAt: question.createdAt,
      } as api.QuestionAuditEntry,
    ]);
    vi.mocked(api.getQuestionRevision).mockResolvedValue({
      ...question,
      answerItems: [{ itemKey: "A", content: "**Công thức** $x^2$", correct: true }],
    });
    const { user } = await detail();
    const button = await screen.findByRole("button", { name: "Xem v1" });
    await user.click(button);
    const revision = await screen.findByRole("region", { name: "Nội dung phiên bản v1" });
    expect(button.getAttribute("aria-pressed")).toBe("true");
    expect(button.closest("li")?.contains(revision)).toBe(true);
    expect(revision.querySelector("strong")?.textContent).toBe("A.");
    expect(revision.querySelector(".katex")).toBeTruthy();
    expect(within(revision).getByText("Công thức").tagName).toBe("STRONG");
    expect(within(revision).getByText(/Trắc nghiệm nhiều lựa chọn.*Sẵn sàng/)).toBeTruthy();
    expect(within(revision).getByText("Đáp án đúng")).toBeTruthy();
    expect(within(revision).queryByText("Sai")).toBeNull();
    await user.click(button);
    expect(screen.queryByRole("region", { name: "Nội dung phiên bản v1" })).toBeNull();
    expect(api.getQuestionRevision).toHaveBeenCalledTimes(1);
  });
  it("displays separate counts for the current and historical revisions", async () => {
    window.history.replaceState(null, "", "/questions?questionId=question-1");
    vi.mocked(api.getQuestionAudit).mockResolvedValue([
      {
        ...questionInput(question),
        actorId: "author-1",
        action: "CREATED",
        version: 1,
        occurredAt: question.createdAt,
      } as api.QuestionAuditEntry,
    ]);
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [latest],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    });
    vi.mocked(api.getQuestionRevision).mockResolvedValue(question);
    vi.mocked(api.getQuestionUsageStatistics).mockImplementation(
      async (_url, _session, _workspace, _question, version) =>
        version === 1
          ? { usageCount: 3, exposureCount: 21, answeredCount: 18 }
          : { usageCount: 1, exposureCount: 5, answeredCount: 4 },
    );
    const user = userEvent.setup();
    render(<QuestionBank />);
    const current = await screen.findByRole("region", { name: "Thống kê sử dụng v2" });
    expect(await within(current).findByText("5")).toBeTruthy();
    expect(within(current).getByText("Lượt hiển thị").nextElementSibling?.textContent).toBe("5");
    expect(within(current).getByText("Lượt trả lời").nextElementSibling?.textContent).toBe("4");
    expect(within(current).getByText("Lượt dùng").nextElementSibling?.textContent).toBe("1");

    await user.click(await screen.findByRole("button", { name: "Xem v1" }));
    const historical = await screen.findByRole("region", { name: "Thống kê sử dụng v1" });
    expect(await within(historical).findByText("21")).toBeTruthy();
    expect(within(historical).getByText("Lượt trả lời").nextElementSibling?.textContent).toBe("18");
    expect(within(historical).getByText("Lượt dùng").nextElementSibling?.textContent).toBe("3");
  });
  it("opens and focuses historical statistics from a version link", async () => {
    window.history.replaceState(null, "", "/questions?questionId=question-1&questionVersion=1");
    vi.mocked(api.getQuestionAudit).mockResolvedValue([
      {
        ...questionInput(question),
        actorId: "author-1",
        action: "CREATED",
        version: 1,
        occurredAt: question.createdAt,
      } as api.QuestionAuditEntry,
    ]);
    vi.mocked(api.getQuestionRevision).mockResolvedValue(question);
    vi.mocked(api.getQuestionUsageStatistics).mockImplementation(
      async (_url, _session, _workspace, _question, version) =>
        version === 1
          ? { usageCount: 1, exposureCount: 18, answeredCount: 15 }
          : { usageCount: 2, exposureCount: 0, answeredCount: 0 },
    );
    const user = userEvent.setup();
    render(<QuestionBank />);
    const revision = await screen.findByRole("region", { name: "Nội dung phiên bản v1" });
    const statistics = await within(revision).findByRole("region", { name: "Thống kê sử dụng v1" });
    expect(await within(statistics).findByText("18")).toBeTruthy();
    expect(document.activeElement).toBe(statistics);
    expect(window.location.search).toContain("questionVersion=1");
    expect(
      screen.getByText("Chưa có dữ liệu ghi nhận mở câu hoặc nộp bài cho phiên bản này."),
    ).toBeTruthy();
    expect(screen.getByText("Dữ liệu chấm điểm")).toBeTruthy();
    await user.click(screen.getByRole("button", { name: "Đóng chi tiết câu hỏi" }));
    expect(window.location.search).not.toContain("questionVersion");
  });
  it("retries a statistics error, shows loading and renders a zero activity state", async () => {
    let finish!: (statistics: api.QuestionUsageStatistics) => void;
    vi.mocked(api.getQuestionUsageStatistics)
      .mockRejectedValueOnce(new ApiError(500, {}))
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finish = resolve;
        }),
      );
    const { user } = await detail();
    const statistics = await screen.findByRole("region", { name: "Thống kê sử dụng v1" });
    expect(await within(statistics).findByText("Không thể tải thống kê.")).toBeTruthy();
    await user.click(within(statistics).getByRole("button", { name: "Thử tải lại thống kê" }));
    expect(within(statistics).getByRole("status").textContent).toBe("Đang tải thống kê…");
    expect(
      (within(statistics).getByRole("button", { name: "Đang tải lại…" }) as HTMLButtonElement)
        .disabled,
    ).toBe(true);
    await act(async () => finish({ usageCount: 0, exposureCount: 0, answeredCount: 0 }));
    expect(within(statistics).getAllByText("0")).toHaveLength(3);
    expect(within(statistics).getByText("Chưa ghi nhận hoạt động cho phiên bản này.")).toBeTruthy();
  });
  it("shows unavailable statistics without rendering counts when the API denies access", async () => {
    vi.mocked(api.getQuestionUsageStatistics).mockRejectedValue(new ApiError(403, {}));
    await detail();
    const statistics = await screen.findByRole("region", { name: "Thống kê sử dụng v1" });
    expect((await within(statistics).findByRole("alert")).textContent).toBe(
      "Thống kê phiên bản này không khả dụng với bạn.",
    );
    expect(within(statistics).queryByText("Lượt dùng")).toBeNull();
  });
  it("shows the usual expired-session message for an unauthorized statistics request", async () => {
    vi.mocked(api.getQuestionUsageStatistics).mockRejectedValue(new ApiError(401, {}));
    await detail();
    const statistics = await screen.findByRole("region", { name: "Thống kê sử dụng v1" });
    expect((await within(statistics).findByRole("alert")).textContent).toBe(
      "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
    );
    expect(within(statistics).queryByRole("button")).toBeNull();
  });
  it("does not show a pending retry button when a new session reloads statistics", async () => {
    vi.mocked(api.getQuestionUsageStatistics)
      .mockRejectedValueOnce(new ApiError(500, {}))
      .mockImplementation(() => new Promise(() => {}));
    const props = {
      baseUrl: "https://api.example.test",
      session: context.session,
      workspaceId: context.workspace.workspaceId,
      questionId: question.id,
      version: question.version,
    };
    const user = userEvent.setup();
    const { rerender } = render(<QuestionUsageStatisticsPanel {...props} />);
    await user.click(await screen.findByRole("button", { name: "Thử tải lại thống kê" }));
    expect(screen.getByRole("button", { name: "Đang tải lại…" })).toBeTruthy();
    rerender(
      <QuestionUsageStatisticsPanel
        {...props}
        session={{ ...props.session, accessToken: "renewed-test-session" }}
      />,
    );
    expect(screen.getByText("Đang tải thống kê…")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Đang tải lại…" })).toBeNull();
  });
  it("changes lifecycle separately, disables actions while submitting and refreshes detail", async () => {
    let finish!: (question: api.Question) => void;
    vi.mocked(api.transitionQuestionLifecycle).mockReturnValue(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    const { user } = await detail();
    const archive = screen.getByRole("button", { name: "Lưu trữ" });
    await user.click(archive);
    expect((archive as HTMLButtonElement).disabled).toBe(true);
    expect(archive.textContent).toBe("Đang chuyển…");
    expect(archive.parentElement?.getAttribute("aria-busy")).toBe("true");
    expect(api.transitionQuestionLifecycle).toHaveBeenCalledWith(
      expect.any(String),
      context.session,
      "workspace-1",
      question.id,
      { targetLifecycle: "ARCHIVED", expectedVersion: 1 },
    );
    await act(async () => finish({ ...question, lifecycle: "ARCHIVED", version: 2 }));
    expect(await within(screen.getByRole("dialog")).findByText("Đã lưu trữ")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Chỉnh sửa" })).toBeNull();
    expect(
      within(screen.getByRole("dialog"))
        .getByText("Đã chuyển sang Đã lưu trữ.")
        .getAttribute("role"),
    ).toBe("status");
    expect(api.updateQuestion).not.toHaveBeenCalled();
  });
  it("lists metadata failures from a lifecycle transition and allows retry", async () => {
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [{ ...question, lifecycle: "DRAFT" }],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    });
    vi.mocked(api.transitionQuestionLifecycle).mockRejectedValue(
      new ApiError(422, {
        code: "QUESTION_METADATA_INCOMPLETE",
        detail: "Câu hỏi chưa đủ metadata tối thiểu.",
        errors: [
          {
            field: "/subject",
            code: "REQUIRED",
            message: "Chọn môn học trước khi chuyển trạng thái.",
          },
          {
            field: "/concepts",
            code: "REQUIRED",
            message: "Gắn ít nhất một khái niệm trước khi chuyển trạng thái.",
          },
        ],
      }),
    );
    const { user } = await detail();
    await user.click(screen.getByRole("button", { name: "Đánh dấu sẵn sàng" }));
    const alert = await screen.findByRole("alert");
    expect(within(alert).getAllByRole("listitem")).toHaveLength(2);
    expect(alert.textContent).toContain("Gắn ít nhất một khái niệm");
    expect(
      (screen.getByRole("button", { name: "Đánh dấu sẵn sàng" }) as HTMLButtonElement).disabled,
    ).toBe(false);
  });
  it("offers approval to a separate reviewer without publish and displays transition history", async () => {
    context.canAuthor = false;
    context.canReview = true;
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [
        { ...question, authorId: "another-author", visibility: "PLATFORM", lifecycle: "REVIEW" },
      ],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    });
    vi.mocked(api.getQuestionAudit).mockResolvedValue([
      {
        actorId: "another-author",
        action: "TRANSITIONED",
        version: 1,
        visibility: "PLATFORM",
        occurredAt: question.updatedAt,
        fromLifecycle: "DRAFT",
        toLifecycle: "REVIEW",
      } as api.QuestionAuditEntry,
    ]);
    const { user } = await detail();
    expect(screen.queryByRole("button", { name: "Chỉnh sửa" })).toBeNull();
    expect(await screen.findByText(/Chuyển trạng thái: Nháp → Chờ duyệt/)).toBeTruthy();
    vi.mocked(api.transitionQuestionLifecycle).mockResolvedValue({
      ...question,
      authorId: "another-author",
      visibility: "PLATFORM",
      lifecycle: "APPROVED",
      version: 2,
    });
    const approve = screen.getByRole("button", { name: "Duyệt" });
    expect(approve.className).toContain("bg-brand");
    await user.click(approve);
    expect(await within(screen.getByRole("dialog")).findByText("Đã duyệt")).toBeTruthy();
    expect(
      within(screen.getByRole("dialog")).getByText("Đã chuyển sang Đã duyệt.").getAttribute("role"),
    ).toBe("status");
    expect(api.transitionQuestionLifecycle).toHaveBeenCalledWith(
      expect.any(String),
      context.session,
      "workspace-1",
      question.id,
      { targetLifecycle: "APPROVED", expectedVersion: 1 },
    );
  });
  it("lets an organization reviewer archive without author or publish permissions", async () => {
    context.canAuthor = false;
    context.canReview = true;
    context.canPublish = false;
    const approved: api.Question = {
      ...question,
      authorId: "another-author",
      visibility: "ORGANIZATION",
      lifecycle: "APPROVED",
    };
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [approved],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    });
    vi.mocked(api.transitionQuestionLifecycle).mockResolvedValue({
      ...approved,
      lifecycle: "ARCHIVED",
      version: 2,
    });
    const { user } = await detail();
    expect(screen.queryByRole("button", { name: "Chỉnh sửa" })).toBeNull();
    await user.click(screen.getByRole("button", { name: "Lưu trữ" }));
    expect(
      await within(screen.getByRole("dialog")).findByText("Đã chuyển sang Đã lưu trữ."),
    ).toBeTruthy();
    expect(api.transitionQuestionLifecycle).toHaveBeenCalledWith(
      expect.any(String),
      context.session,
      "workspace-1",
      question.id,
      { targetLifecycle: "ARCHIVED", expectedVersion: 1 },
    );
    expect(screen.queryByRole("button", { name: "Lưu trữ" })).toBeNull();
  });
  it("removes lifecycle from content editing and hides PLATFORM without publish", async () => {
    await editor();
    const dialog = screen.getByRole("dialog");
    expect(within(dialog).queryByRole("combobox", { name: "Trạng thái" })).toBeNull();
    const visibility = within(dialog).getByRole("combobox", { name: /Phạm vi sở hữu/ });
    expect(within(visibility).queryByRole("option", { name: "Nền tảng" })).toBeNull();
  });
  it("keeps the current PLATFORM value visible when an author's publish permission was revoked", async () => {
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [{ ...question, lifecycle: "DRAFT", visibility: "PLATFORM" }],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    });
    await editor();
    const visibility = within(screen.getByRole("dialog")).getByRole("combobox", {
      name: /Phạm vi sở hữu/,
    });
    expect((visibility as HTMLSelectElement).value).toBe("PLATFORM");
    expect(within(visibility).getByRole("option", { name: "Nền tảng" })).toBeTruthy();
  });
  it("does not keep transition errors when opening a different question", async () => {
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [
        { ...question, lifecycle: "DRAFT" },
        { ...question, id: "question-2", lifecycle: "DRAFT", content: "Câu hỏi thứ hai" },
      ],
      page: 0,
      size: 20,
      totalItems: 2,
      totalPages: 1,
      hasNext: false,
    });
    vi.mocked(api.transitionQuestionLifecycle).mockRejectedValue(
      new ApiError(422, {
        code: "QUESTION_METADATA_INCOMPLETE",
        detail: "Thiếu concept.",
        errors: [
          { field: "/concepts", code: "REQUIRED", message: "Gắn concept trước khi chuyển." },
        ],
      }),
    );
    const { user } = await detail();
    await user.click(screen.getByRole("button", { name: "Đánh dấu sẵn sàng" }));
    expect(await screen.findByRole("alert")).toBeTruthy();
    await user.click(screen.getByRole("button", { name: "Đóng chi tiết câu hỏi" }));
    await user.click(screen.getByRole("button", { name: /Câu hỏi thứ hai/ }));
    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.queryByText("Gắn concept trước khi chuyển.")).toBeNull();
  });
  it("offers archive after blocked deletion and archives fresh content with its version", async () => {
    vi.mocked(api.deleteQuestion).mockRejectedValue(
      new ApiError(409, { code: "QUESTION_ALREADY_PUBLISHED", detail: "Hãy lưu trữ câu hỏi." }),
    );
    const { user } = await detail();
    await user.click(screen.getByRole("button", { name: "Xoá câu hỏi" }));
    await user.click(screen.getByRole("button", { name: "Xác nhận xoá" }));
    await user.click(await screen.findByRole("button", { name: "Lưu trữ câu hỏi" }));
    await waitFor(() => expect(api.transitionQuestionLifecycle).toHaveBeenCalled());
    expect(vi.mocked(api.transitionQuestionLifecycle).mock.calls[0][4]).toMatchObject({
      expectedVersion: 2,
      targetLifecycle: "ARCHIVED",
    });
    expect(await within(screen.getByRole("dialog")).findByText("Đã lưu trữ câu hỏi.")).toBeTruthy();
  });
  it("keeps an archive conflict visible and lets the teacher retry against a fresh version", async () => {
    vi.mocked(api.deleteQuestion).mockRejectedValue(
      new ApiError(409, { code: "QUESTION_ALREADY_PUBLISHED", detail: "Hãy lưu trữ câu hỏi." }),
    );
    vi.mocked(api.transitionQuestionLifecycle).mockRejectedValueOnce(conflict());
    const { user } = await detail();
    await user.click(screen.getByRole("button", { name: "Xoá câu hỏi" }));
    await user.click(screen.getByRole("button", { name: "Xác nhận xoá" }));
    await user.click(await screen.findByRole("button", { name: "Lưu trữ câu hỏi" }));
    expect((await screen.findByRole("alert")).textContent).toBe("Phiên bản đã thay đổi.");
    expect(screen.queryByText("Đã lưu trữ câu hỏi.")).toBeNull();
    vi.mocked(api.getQuestion).mockResolvedValue({ ...latest, version: 3 });
    await user.click(screen.getByRole("button", { name: "Lưu trữ câu hỏi" }));
    await waitFor(() => expect(api.transitionQuestionLifecycle).toHaveBeenCalledTimes(2));
    expect(vi.mocked(api.transitionQuestionLifecycle).mock.calls[1][4].expectedVersion).toBe(3);
  });
  it("shows a revoked permission error within the editor", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValue(
      new ApiError(403, { code: "ACCESS_DENIED", detail: "Bạn không có quyền chỉnh sửa câu hỏi." }),
    );
    const user = await editor();
    await changeAndSave(user);
    expect(
      await within(screen.getByRole("dialog")).findByText(
        /Câu hỏi đã bị xoá hoặc bạn không còn quyền/,
      ),
    ).toBeTruthy();
  });
  it("announces successful deletion", async () => {
    vi.mocked(api.deleteQuestion).mockResolvedValue();
    const { user } = await detail();
    await user.click(screen.getByRole("button", { name: "Xoá câu hỏi" }));
    await user.click(screen.getByRole("button", { name: "Xác nhận xoá" }));
    expect(await screen.findByText("Đã xoá câu hỏi.")).toBeTruthy();
    expect(screen.queryByRole("dialog")).toBeNull();
  });
  it("focuses the modal, traps Tab and restores focus when closing", async () => {
    const { user, card } = await detail();
    const modal = screen.getByRole("dialog");
    const close = within(modal).getByRole("button", { name: "Đóng chi tiết câu hỏi" });
    expect(document.activeElement).toBe(close);
    await user.tab({ shift: true });
    expect(document.activeElement).toBe(within(modal).getByRole("button", { name: "Xoá câu hỏi" }));
    await user.tab();
    expect(document.activeElement).toBe(close);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(document.activeElement).toBe(card);
  });

  it("shows save success inside the detail dialog and clears it on the next edit", async () => {
    const user = await editor();
    await changeAndSave(user);
    const dialog = screen.getByRole("dialog");
    expect(await within(dialog).findByText("Đã lưu câu hỏi v3.")).toBeTruthy();
    await user.click(within(dialog).getByRole("button", { name: "Chỉnh sửa" }));
    expect(screen.queryByText("Đã lưu câu hỏi v3.")).toBeNull();
  });
  it("expires a no-op notice after a few seconds inside the dialog", async () => {
    const user = await editor();
    vi.useFakeTimers({ shouldAdvanceTime: true });
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    expect(within(screen.getByRole("dialog")).getByText(/Không có thay đổi/)).toBeTruthy();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(6000);
    });
    expect(screen.queryByText(/Không có thay đổi/)).toBeNull();
  });
  it("keeps another teacher's subject when applying a local answer change", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
    const user = await editor();
    await user.click(screen.getAllByRole("radio", { name: "Đúng" })[1]);
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await user.click(await screen.findByText("Xem khác biệt rồi sửa lại"));
    expect(screen.getByText("Môn học · Người khác sửa")).toBeTruthy();
    expect(screen.getByText("Loại câu hỏi và đáp án · Bạn sửa")).toBeTruthy();
    await user.click(screen.getByRole("button", { name: "Áp dụng bản nháp lên v2" }));
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await waitFor(() => expect(api.updateQuestion).toHaveBeenCalledTimes(2));
    expect(vi.mocked(api.updateQuestion).mock.calls[1][4]).toMatchObject({
      content: latest.content,
      subject: latest.subject,
      expectedVersion: 2,
    });
    expect(vi.mocked(api.updateQuestion).mock.calls[1][4].answerItems[1].correct).toBe(true);
  });
  it("keeps type and grading configuration together when both teachers change the answer configuration", async () => {
    vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
    vi.mocked(api.getQuestion).mockResolvedValue({
      ...latest,
      type: "ESSAY",
      answerItems: [],
      gradingGuide: "Rubric của người khác",
    });
    const user = await editor();
    await user.click(screen.getAllByRole("radio", { name: "Đúng" })[1]);
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await user.click(await screen.findByText("Xem khác biệt rồi sửa lại"));
    expect(screen.getByText("Loại câu hỏi và đáp án · Cả hai sửa")).toBeTruthy();
    await user.click(screen.getByRole("button", { name: "Áp dụng bản nháp lên v2" }));
    await user.click(screen.getByRole("button", { name: "Lưu câu hỏi" }));
    await waitFor(() => expect(api.updateQuestion).toHaveBeenCalledTimes(2));
    const input = vi.mocked(api.updateQuestion).mock.calls[1][4];
    expect(input).toMatchObject({
      type: "MULTIPLE_CHOICE",
      gradingGuide: null,
      shortAnswer: null,
      shortAnswerMaxLength: null,
      subject: latest.subject,
      expectedVersion: 2,
    });
    expect(input.answerItems[1].correct).toBe(true);
  });
  it.each(["escape", "backdrop", "cancel"])(
    "asks before discarding a dirty draft through %s",
    async (action) => {
      const user = await editor();
      await user.type(screen.getByRole("textbox", { name: "Nội dung soạn thảo" }), " thêm");
      if (action === "escape") await user.keyboard("{Escape}");
      else if (action === "backdrop") await user.click(screen.getByRole("dialog"));
      else await user.click(screen.getByRole("button", { name: "Hủy" }));
      expect(screen.getByRole("alertdialog", { name: "Bỏ thay đổi chưa lưu?" })).toBeTruthy();
      await user.click(screen.getByRole("button", { name: "Tiếp tục sửa" }));
      expect(
        (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
      ).toBe(question.content + " thêm");
      await user.keyboard("{Escape}");
      await user.click(screen.getByRole("button", { name: "Bỏ thay đổi" }));
      expect(screen.queryByRole("textbox", { name: "Nội dung soạn thảo" })).toBeNull();
    },
  );
  it("focuses the safe choice so Escape then Enter keeps the unsaved draft", async () => {
    const user = await editor();
    await user.type(screen.getByRole("textbox", { name: "Nội dung soạn thảo" }), " thêm");
    await user.keyboard("{Escape}");
    const prompt = screen.getByRole("alertdialog", { name: "Bỏ thay đổi chưa lưu?" });
    expect(document.activeElement).toBe(
      within(prompt).getByRole("button", { name: "Tiếp tục sửa" }),
    );
    await user.keyboard("{Enter}");
    expect(screen.queryByRole("alertdialog")).toBeNull();
    expect(
      (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
    ).toBe(question.content + " thêm");
    expect(api.updateQuestion).not.toHaveBeenCalled();
  });
  it("does not ask to discard after reverting an uncontrolled metadata field", async () => {
    const user = await editor();
    const subject = within(screen.getByRole("dialog")).getByRole("textbox", { name: /Môn học/ });
    await user.clear(subject);
    await user.type(subject, "Hoá");
    await user.clear(subject);
    await user.type(subject, question.subject);
    await user.keyboard("{Escape}");
    expect(screen.queryByRole("alertdialog")).toBeNull();
    expect(screen.queryByRole("textbox", { name: "Nội dung soạn thảo" })).toBeNull();
  });
  it.each([403, 404])(
    "preserves a copyable draft and exit when PATCH directly returns %s",
    async (status) => {
      vi.mocked(api.updateQuestion).mockRejectedValueOnce(
        new ApiError(status, { code: status === 403 ? "ACCESS_DENIED" : "QUESTION_NOT_FOUND" }),
      );
      const user = await editor();
      await changeAndSave(user);
      expect(
        await within(screen.getByRole("dialog")).findByText(
          /Câu hỏi đã bị xoá hoặc bạn không còn quyền/,
        ),
      ).toBeTruthy();
      const copy = screen.getByRole("textbox", {
        name: "Bản nháp để sao chép",
      }) as HTMLTextAreaElement;
      expect(copy.value).toContain("Bản đang sửa");
      expect(copy.value).toContain("Phương án A");
      expect(copy.readOnly).toBe(true);
      await user.click(copy);
      expect(copy.selectionEnd).toBe(copy.value.length);
      expect(api.getQuestion).not.toHaveBeenCalled();
      expect(vi.mocked(api.updateQuestion).mock.calls[0][4].expectedVersion).toBe(1);
      expect(
        (screen.getByRole("button", { name: "Lưu câu hỏi" }) as HTMLButtonElement).disabled,
      ).toBe(true);
      expect(screen.queryByRole("button", { name: "Thử tải lại bản mới nhất" })).toBeNull();
      await user.click(screen.getByRole("button", { name: /Đóng editor và tải lại danh sách/ }));
      await waitFor(() => expect(api.searchQuestions).toHaveBeenCalledTimes(2));
      expect(api.updateQuestion).toHaveBeenCalledTimes(1);
      expect(screen.queryByRole("dialog")).toBeNull();
    },
  );
  it.each([403, 404])(
    "offers a copyable draft and exit instead of retrying a terminal %s",
    async (status) => {
      vi.mocked(api.updateQuestion).mockRejectedValueOnce(conflict());
      vi.mocked(api.getQuestion).mockRejectedValueOnce(new ApiError(status, {}));
      const user = await editor();
      await changeAndSave(user);
      expect(await screen.findByText(/Câu hỏi đã bị xoá hoặc bạn không còn quyền/)).toBeTruthy();
      const copy = screen.getByRole("textbox", {
        name: "Bản nháp để sao chép",
      }) as HTMLTextAreaElement;
      expect(copy.value).toContain("Bản đang sửa");
      expect(copy.value).toContain("Phương án A");
      await user.click(copy);
      expect(copy.selectionEnd).toBe(copy.value.length);
      expect(screen.queryByRole("button", { name: "Thử tải lại bản mới nhất" })).toBeNull();
      await user.click(screen.getByRole("button", { name: /Đóng editor và tải lại danh sách/ }));
      await waitFor(() => expect(api.searchQuestions).toHaveBeenCalledTimes(2));
      expect(screen.queryByRole("dialog")).toBeNull();
    },
  );
  it("keeps raw LaTeX unchanged when opening and previewing the real content editor", async () => {
    const latexQuestion = {
      ...question,
      content: String.raw`Tính $\frac{1}{2}$ và \[x^2\].

**Giải thích**`,
    };
    vi.mocked(api.searchQuestions).mockResolvedValue({
      items: [latexQuestion],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    });
    const user = userEvent.setup();
    render(<QuestionBank />);
    const stem = await screen.findByText(
      (_, element) => element?.tagName === "P" && Boolean(element.textContent?.startsWith("Tính ")),
    );
    await user.click(stem.closest("button")!);
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Chỉnh sửa" }));
    expect(
      (screen.getByRole("textbox", { name: "Nội dung soạn thảo" }) as HTMLTextAreaElement).value,
    ).toBe(latexQuestion.content);
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Xem trước" }));
    await user.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Tiếp tục soạn" }),
    );
    expect(
      (
        within(screen.getByRole("dialog")).getByRole("textbox", {
          name: "Nội dung soạn thảo",
        }) as HTMLTextAreaElement
      ).value,
    ).toBe(latexQuestion.content);
    await user.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Lưu câu hỏi" }),
    );
    expect(api.updateQuestion).not.toHaveBeenCalled();
    expect(within(screen.getByRole("dialog")).getByText(/Không có thay đổi/)).toBeTruthy();
  });
  it("hides editing and destructive actions from readers", async () => {
    context.canAuthor = false;
    await detail();
    expect(screen.queryByRole("button", { name: "Chỉnh sửa" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Xoá câu hỏi" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Tạo câu hỏi" })).toBeNull();
  });
});

it("keeps import closed until the author opens the dedicated dialog", async () => {
  render(<QuestionBank />);
  await screen.findByRole("button", { name: "Nhập từ Word" });
  expect(screen.queryByLabelText("Nhập câu hỏi từ tài liệu")).toBeNull();
  expect(api.listQuestionImports).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: "Nhập từ Word" }));
  expect(screen.getByRole("dialog", { name: "Nhập từ Word" })).toBeTruthy();
  expect(screen.getByLabelText("Tài liệu Word")).toBeTruthy();
  await waitFor(() => expect(api.listQuestionImports).toHaveBeenCalled());
});

it.each([false, true])(
  "keeps a real import editor private and submits explicit field acknowledgement (locked: %s)",
  async (locked) => {
    const imported: api.QuestionImport = {
      id: "import-review",
      fileName: "sample.docx",
      extractorVersion: "docx-parser-v1",
      status: "REVIEW_REQUIRED",
      errorCode: null,
      attempts: 1,
      manualRetries: 0,
      pageCount: 1,
      pageEstimated: true,
      subject: "Toán",
      checkpoint: "{}",
      createdAt: question.createdAt,
      updatedAt: question.updatedAt,
      candidates: [
        {
          ...question,
          concepts: ["Số học"],
          conceptIds: locked ? ["concept-locked"] : undefined,
          confidence: { content: 1, type: 1, options: 1, mediaFormula: 1, answer: 1, taxonomy: 1 },
          unresolved: [],
          duplicateOf: null,
          savedQuestionId: null,
          sourceRef: "I:1",
          section: "I",
          pageStart: 1,
          pageEnd: 1,
          pageEstimated: true,
          status: "PENDING",
        },
      ],
    };
    vi.mocked(api.listQuestionImports).mockResolvedValue([imported]);
    if (locked) {
      vi.mocked(api.getImportConceptSuggestions).mockResolvedValue({
        modelVersion: "lexical-concept-v1",
        highConfidenceThreshold: 0.9,
        items: [
          {
            candidateIndex: 0,
            candidateStatus: "PENDING",
            locked: true,
            open: [],
            confirmed: [
              {
                suggestionId: "suggestion-locked",
                conceptId: "concept-locked",
                label: {
                  name: "Đạo hàm đã chọn",
                  subjectName: "Toán",
                  chapterName: "Giải tích",
                  lessonName: "Đạo hàm",
                  platform: true,
                  selectable: true,
                },
                confidence: 0.95,
                highConfidence: true,
                origin: "AI",
                modelVersion: "lexical-concept-v1",
                status: "CONFIRMED",
                primary: true,
                reviewedBy: "author-1",
                reviewedAt: "2026-12-03T07:05:00Z",
                reviewMode: "BULK",
              },
            ],
          },
        ],
      });
    }
    vi.spyOn(api, "getQuestionImport").mockResolvedValue(imported);
    const verify = vi.spyOn(api, "verifyImportedQuestion").mockResolvedValue(question);
    render(<QuestionBank />);
    fireEvent.click(await screen.findByRole("button", { name: "Nhập từ Word" }));
    fireEvent.click(await screen.findByRole("button", { name: "sample.docx · Cần duyệt" }));
    fireEvent.click(await screen.findByRole("button", { name: "Duyệt câu 1" }));
    const review = within(screen.getByRole("dialog", { name: "Duyệt câu 1" }));
    const visibility = review.getByRole("combobox", {
      name: /Phạm vi sở hữu/,
    }) as HTMLSelectElement;
    expect(visibility.disabled).toBe(true);
    expect(visibility.options).toHaveLength(1);
    expect(visibility.value).toBe("PRIVATE");
    if (locked) {
      const chips = await review.findByRole("list", { name: "Khái niệm đã xác nhận" });
      expect(within(chips).getByText("Đạo hàm đã chọn")).toBeTruthy();
      expect(review.queryByRole("textbox", { name: /^Khái niệm$/ })).toBeNull();
    }
    fireEvent.click(review.getByRole("button", { name: "Đã kiểm tra tất cả" }));
    fireEvent.click(review.getByRole("button", { name: "Lưu câu hỏi" }));
    await waitFor(() =>
      expect(verify).toHaveBeenCalledWith(
        expect.anything(),
        expect.anything(),
        "workspace-1",
        "import-review",
        0,
        expect.objectContaining({ visibility: "PRIVATE", concepts: locked ? [] : ["Số học"] }),
        api.importFields,
        false,
      ),
    );
  },
);

it("explains unresolved answer and taxonomy fields and blocks saving until they are filled", async () => {
  const imported: api.QuestionImport = {
    id: "import-unresolved",
    fileName: "de-thi.docx",
    extractorVersion: "docx-parser-v1",
    status: "REVIEW_REQUIRED",
    errorCode: null,
    attempts: 1,
    manualRetries: 0,
    pageCount: 1,
    pageEstimated: true,
    subject: "toan-12",
    checkpoint: "{}",
    createdAt: question.createdAt,
    updatedAt: question.updatedAt,
    candidates: [
      {
        ...question,
        answerItems: question.answerItems.map((item) => ({ ...item, correct: false })),
        concepts: [],
        cognitiveLevel: null,
        confidence: {
          content: 1,
          type: 1,
          options: 1,
          mediaFormula: 1,
          answer: 0.4,
          taxonomy: 0.4,
        },
        unresolved: ["answer", "taxonomy"],
        duplicateOf: null,
        savedQuestionId: null,
        sourceRef: "I:1",
        section: "I",
        pageStart: 1,
        pageEnd: 1,
        pageEstimated: true,
        status: "PENDING",
      },
    ],
  };
  vi.mocked(api.listQuestionImports).mockResolvedValue([imported]);
  vi.spyOn(api, "getQuestionImport").mockResolvedValue(imported);
  const verify = vi.spyOn(api, "verifyImportedQuestion").mockResolvedValue(question);
  render(<QuestionBank />);
  fireEvent.click(await screen.findByRole("button", { name: "Nhập từ Word" }));
  fireEvent.click(await screen.findByRole("button", { name: "de-thi.docx · Cần duyệt" }));
  expect(await screen.findByText("Cần xử lý: Đáp án, Phân loại")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Duyệt câu 1" }));
  const review = within(screen.getByRole("dialog", { name: "Duyệt câu 1" }));
  const answerCheck = review.getByRole("button", { name: /Đáp án \/ hướng dẫn chấm/ });
  await waitFor(() => expect((answerCheck as HTMLButtonElement).disabled).toBe(true));
  expect(review.getAllByText(/Chưa có đáp án đúng/).length).toBeGreaterThan(0);
  expect(review.getAllByText(/Chưa có ít nhất một khái niệm/).length).toBeGreaterThan(0);
  fireEvent.click(review.getByRole("button", { name: "Đã kiểm tra tất cả" }));
  const save = review.getByRole("button", { name: "Lưu câu hỏi" }) as HTMLButtonElement;
  expect(save.disabled).toBe(true);
  fireEvent.click(review.getAllByRole("radio", { name: "Đúng" })[1]);
  fireEvent.change(review.getByRole("textbox", { name: /Khái niệm/ }), {
    target: { value: "Vectơ" },
  });
  await waitFor(() => expect((answerCheck as HTMLButtonElement).disabled).toBe(false));
  fireEvent.click(review.getByRole("button", { name: "Đã kiểm tra tất cả" }));
  await waitFor(() => expect(save.disabled).toBe(false));
  fireEvent.click(save);
  await waitFor(() =>
    expect(verify).toHaveBeenCalledWith(
      expect.anything(),
      expect.anything(),
      "workspace-1",
      "import-unresolved",
      0,
      expect.objectContaining({ concepts: ["Vectơ"] }),
      api.importFields,
      false,
    ),
  );
});

describe("duplicate question deep links", () => {
  it("keeps an off-page detail open when the slower list finishes and preserves its URL", async () => {
    let finish!: (page: api.QuestionPage) => void;
    vi.mocked(api.searchQuestions).mockReturnValue(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    window.history.replaceState(null, "", "/questions?questionId=question-1");
    render(<QuestionBank />);
    await screen.findByRole("dialog", { name: "Chi tiết câu hỏi" });
    await act(async () =>
      finish({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0, hasNext: false }),
    );
    expect(screen.getByRole("dialog", { name: "Chi tiết câu hỏi" })).toBeTruthy();
    expect(new URLSearchParams(window.location.search).get("questionId")).toBe("question-1");
    fireEvent.click(screen.getByRole("button", { name: "Đóng chi tiết câu hỏi" }));
    expect(new URLSearchParams(window.location.search).has("questionId")).toBe(false);
  });
  it.each([403, 404])(
    "shows a safe Vietnamese error for inaccessible detail (%s)",
    async (status) => {
      vi.mocked(api.getQuestion).mockRejectedValue(
        new ApiError(status, { code: "QUESTION_NOT_FOUND", detail: "fixture error" }),
      );
      window.history.replaceState(null, "", "/questions?questionId=hidden");
      render(<QuestionBank />);
      await screen.findByText("Không thể mở câu hỏi. Bạn có thể không có quyền xem câu này.");
      expect(screen.queryByRole("dialog", { name: "Chi tiết câu hỏi" })).toBeNull();
    },
  );
});

it("keeps upload outcomes mounted on Escape/backdrop while busy and clears importId on close", async () => {
  let rejectUpload!: (reason: Error) => void;
  vi.spyOn(api, "extractQuestions").mockReturnValue(
    new Promise((_, reject) => {
      rejectUpload = reject;
    }),
  );
  render(<QuestionBank />);
  fireEvent.click(await screen.findByRole("button", { name: "Nhập từ Word" }));
  window.history.replaceState(null, "", "/questions?importId=upload-workspace");
  fireEvent.change(screen.getByLabelText("Tài liệu Word"), {
    target: { files: [new File(["word"], "upload.docx")] },
  });
  const close = screen.getByRole("button", { name: "Đóng nhập từ word" }) as HTMLButtonElement;
  await waitFor(() => expect(close.disabled).toBe(true));
  fireEvent.keyDown(document, { key: "Escape" });
  fireEvent.click(screen.getByRole("dialog", { name: "Nhập từ Word" }));
  expect(screen.getByRole("dialog", { name: "Nhập từ Word" })).toBeTruthy();
  rejectUpload(new Error("Không thể nhận tệp thử nghiệm."));
  await screen.findByText("Không thể nhận tệp thử nghiệm.");
  expect(screen.getByText("upload.docx")).toBeTruthy();
  await waitFor(() => expect(close.disabled).toBe(false));
  fireEvent.click(close);
  expect(new URLSearchParams(window.location.search).has("importId")).toBe(false);
});
