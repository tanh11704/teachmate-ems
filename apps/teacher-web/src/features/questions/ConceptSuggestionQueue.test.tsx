// @vitest-environment jsdom
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import * as api from "./api";
import { ConceptSuggestionQueue } from "./ConceptSuggestionQueue";
import { useConceptSuggestions } from "./useConceptSuggestions";

vi.mock("./api", () => ({
  getImportConceptSuggestions: vi.fn(),
  generateImportConceptSuggestions: vi.fn(),
  confirmImportConceptSuggestions: vi.fn(),
  reviewImportCandidateConcepts: vi.fn(),
  getQuestionImport: vi.fn(),
}));
vi.mock("./QuestionContent", () => ({
  QuestionContent: ({ value }: { value: string }) => <p>{value}</p>,
}));
vi.mock("./useConceptOptions", () => ({
  useConceptOptions: () => ({
    subjects: [{ id: "math", name: "Toán 12" }],
    selectedSubjectId: "math",
    options: [],
    loading: false,
    error: null,
  }),
}));

const session: LoginSession = {
  accessToken: "teacher-token",
  expiresAt: "2099-12-03T07:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const base = "http://localhost:8080";
const onImportChange = vi.fn();
const candidates: api.ExtractedQuestion[] = Array.from({ length: 3 }, (_, index) => ({
  content: `Nội dung câu ${index + 1}`,
  type: "SHORT_ANSWER",
  answerItems: [],
  shortAnswer: "2",
  shortAnswerMaxLength: 4,
  gradingGuide: null,
  subject: "Toán",
  expectedTimeSeconds: 60,
  cognitiveLevel: "NHAN_BIET",
  concepts: [],
  confidence: { content: 1, type: 1, options: 1, mediaFormula: 1, answer: 1, taxonomy: 0.7 },
  unresolved: ["taxonomy"],
  duplicateOf: null,
  savedQuestionId: null,
  sourceRef: `III:${index + 1}`,
  section: "III",
  pageStart: 1,
  pageEnd: 1,
  pageEstimated: true,
  status: "PENDING",
}));
const refreshed: api.QuestionImport = {
  id: "import-1",
  fileName: "fixture.docx",
  extractorVersion: "docx-parser-v1",
  status: "REVIEW_REQUIRED",
  errorCode: null,
  attempts: 1,
  manualRetries: 0,
  pageCount: 1,
  pageEstimated: true,
  subject: "Toán",
  updatedAt: "2026-12-03T07:05:00Z",
  checkpoint: "{}",
  candidates,
  createdAt: "2026-12-03T06:00:00Z",
};
function suggestion(
  id: string,
  name: string,
  confidence: number,
  highConfidence: boolean,
): api.ConceptSuggestion {
  return {
    suggestionId: id,
    conceptId: `concept-${id}`,
    highConfidence,
    confidence,
    label: {
      name,
      lessonName: "Ứng dụng",
      chapterName: "Giải tích",
      subjectName: "Toán",
      platform: true,
      selectable: true,
    },
    origin: "AI",
    modelVersion: "lexical-concept-v1",
    status: "SUGGESTED",
    primary: false,
    reviewedBy: null,
    reviewedAt: null,
    reviewMode: null,
  };
}
const high1 = suggestion("high-1", "Đạo hàm", 0.92, true);
const high2 = suggestion("high-2", "Giới hạn", 0.87, true);
const low = suggestion("low-1", "Tích phân", 0.54, false);
const locked: api.ConceptSuggestion = {
  ...suggestion("locked", "Cực trị", 0.92, true),
  status: "CONFIRMED",
  primary: true,
  reviewedBy: "teacher",
  reviewedAt: "2026-12-03T07:05:00Z",
  reviewMode: "BULK",
};
const mixed: api.ConceptSuggestionQueue = {
  modelVersion: "lexical-concept-v1",
  highConfidenceThreshold: 0.85,
  items: [
    {
      candidateIndex: 0,
      candidateStatus: "PENDING",
      locked: false,
      confirmed: [],
      open: [high1, high2],
    },
    { candidateIndex: 1, candidateStatus: "PENDING", locked: false, confirmed: [], open: [low] },
    { candidateIndex: 2, candidateStatus: "PENDING", locked: true, confirmed: [locked], open: [] },
  ],
};
const empty = {
  ...mixed,
  items: mixed.items.map((item) => ({ ...item, locked: false, open: [], confirmed: [] })),
};
function deferred<T>() {
  let resolve!: (value: T) => void;
  const value = new Promise<T>((done) => {
    resolve = done;
  });
  return { value, resolve };
}
function Harness({
  importId = "import-1",
  workspaceId = "workspace",
  login = session,
}: {
  importId?: string;
  workspaceId?: string;
  login?: LoginSession;
}) {
  const state = useConceptSuggestions(base, login, workspaceId, importId, onImportChange);
  return (
    <ConceptSuggestionQueue
      session={login}
      workspaceId={workspaceId}
      candidates={candidates}
      state={state}
      disabled={false}
    />
  );
}

beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.getImportConceptSuggestions).mockResolvedValue(mixed);
  vi.mocked(api.getQuestionImport).mockResolvedValue(refreshed);
  HTMLDialogElement.prototype.showModal = function () {
    this.setAttribute("open", "");
  };
  HTMLDialogElement.prototype.close = function () {
    this.removeAttribute("open");
  };
});
afterEach(cleanup);

it("selects only high-confidence suggestions, shows pending and reports each outcome", async () => {
  const completion = deferred<api.ConfirmConceptSuggestionsResult>();
  vi.mocked(api.confirmImportConceptSuggestions).mockReturnValue(completion.value);
  render(<Harness />);
  await screen.findByRole("heading", { name: /Độ tin cậy cao ≥ 85/ });
  expect(screen.getAllByRole("checkbox").map((box) => box.getAttribute("aria-label"))).toEqual([
    "Chọn gợi ý câu 1: Đạo hàm",
    "Chọn gợi ý câu 1: Giới hạn",
  ]);
  expect(
    screen.getByText(/AI · 92% · lexical-concept-v1 · Bạn duyệt 14:05 03\/12\/2026/),
  ).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Chọn tất cả độ tin cậy cao" }));
  fireEvent.click(screen.getByRole("button", { name: "Xác nhận 2 gợi ý" }));
  expect(
    (screen.getByRole("button", { name: "Đang xác nhận…" }) as HTMLButtonElement).disabled,
  ).toBe(true);
  expect(api.confirmImportConceptSuggestions).toHaveBeenCalledWith(
    base,
    session,
    "workspace",
    "import-1",
    ["high-1", "high-2"],
  );
  const cases: [api.ConceptSuggestionConfirmation["result"], string][] = [
    ["CONFIRMED", "Đã lưu"],
    ["SKIPPED_LOW_CONFIDENCE", "Độ tin cậy thấp – duyệt từng câu"],
    ["SKIPPED_LOCKED", "Giáo viên đã khóa"],
    ["SKIPPED_NOT_PENDING", "Câu không còn chờ duyệt"],
    ["SKIPPED_UNAVAILABLE", "Khái niệm không còn dùng được"],
    ["NOT_FOUND", "Không tìm thấy gợi ý"],
  ];
  await act(async () =>
    completion.resolve({
      queue: mixed,
      results: cases.map(([result], index) => ({
        suggestionId: index === 0 ? "high-1" : `result-${index}`,
        candidateIndex: result === "NOT_FOUND" ? null : 0,
        result,
      })),
    }),
  );
  for (const [, label] of cases) expect(await screen.findByText(label)).toBeTruthy();
  expect(document.activeElement).toBe(screen.getByRole("heading", { name: "Kết quả xác nhận" }));
  expect(api.getQuestionImport).toHaveBeenCalledWith(base, session, "workspace", "import-1");
  expect(onImportChange).toHaveBeenCalledWith(refreshed);
});

it("preselects the suggestion and saves lower confidence through single review", async () => {
  const completion = deferred<api.ConceptSuggestionQueue>();
  vi.mocked(api.reviewImportCandidateConcepts).mockReturnValue(completion.value);
  render(<Harness />);
  fireEvent.click(await screen.findByRole("button", { name: "Duyệt câu này: Câu 2" }));
  const selected = screen.getByRole("list", { name: "Khái niệm đã chọn" });
  expect(within(selected).getByText("Tích phân — Khái niệm chính")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Lưu khái niệm" }));
  expect((screen.getByRole("button", { name: "Đang lưu…" }) as HTMLButtonElement).disabled).toBe(
    true,
  );
  expect(api.reviewImportCandidateConcepts).toHaveBeenCalledWith(
    base,
    session,
    "workspace",
    "import-1",
    1,
    { conceptIds: ["concept-low-1"], primaryConceptId: "concept-low-1" },
  );
  await act(async () =>
    completion.resolve({
      ...mixed,
      items: mixed.items.map((item) =>
        item.candidateIndex === 1
          ? {
              ...item,
              locked: true,
              open: [],
              confirmed: [
                {
                  ...low,
                  status: "CONFIRMED",
                  primary: true,
                  reviewedBy: session.user.id,
                  reviewedAt: locked.reviewedAt,
                  reviewMode: "SINGLE",
                },
              ],
            }
          : item,
      ),
    }),
  );
  expect(await screen.findByText("Đã lưu khái niệm cho câu 2.")).toBeTruthy();
  expect(document.activeElement).toBe(screen.getByRole("button", { name: "Sửa khái niệm câu 2" }));
  expect(api.getQuestionImport).toHaveBeenCalledWith(base, session, "workspace", "import-1");
  expect(onImportChange).toHaveBeenCalledWith(refreshed);
  expect(api.confirmImportConceptSuggestions).not.toHaveBeenCalled();
});

it("confirms regeneration only when there are open suggestions", async () => {
  vi.mocked(api.generateImportConceptSuggestions).mockResolvedValue(empty);
  render(<Harness />);
  fireEvent.click(await screen.findByRole("button", { name: "Chương trình của tôi" }));
  fireEvent.click(screen.getByRole("button", { name: "Tạo gợi ý" }));
  const warning = screen.getByRole("dialog", { name: "Tạo lại gợi ý?" });
  expect(api.generateImportConceptSuggestions).not.toHaveBeenCalled();
  fireEvent.click(within(warning).getByRole("button", { name: "Tạo lại gợi ý" }));
  await screen.findByText("Chưa có gợi ý. Chọn môn rồi bấm Tạo gợi ý.");
  expect(api.generateImportConceptSuggestions).toHaveBeenCalledWith(
    base,
    session,
    "workspace",
    "import-1",
    {
      subjectId: "math",
      source: "WORKSPACE",
    },
  );
  fireEvent.click(screen.getByRole("button", { name: "Tạo gợi ý" }));
  expect(screen.queryByRole("dialog", { name: "Tạo lại gợi ý?" })).toBeNull();
  await waitFor(() => expect(api.generateImportConceptSuggestions).toHaveBeenCalledTimes(2));
});

it("shows loading, allows retry after a failure and renders the empty state", async () => {
  vi.mocked(api.getImportConceptSuggestions)
    .mockRejectedValueOnce(new ApiError(503, {}))
    .mockResolvedValueOnce(empty);
  render(<Harness />);
  expect(screen.getByText("Đang tải gợi ý…")).toBeTruthy();
  await screen.findByRole("alert");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(await screen.findByText("Chưa có gợi ý. Chọn môn rồi bấm Tạo gợi ý.")).toBeTruthy();
});

it.each([
  [401, /Phiên đăng nhập đã hết hạn/],
  [403, /Bạn chưa có quyền duyệt khái niệm/],
])("renders an auth failure (%i) without retry", async (status, expected) => {
  vi.mocked(api.getImportConceptSuggestions).mockRejectedValue(new ApiError(status, {}));
  render(<Harness />);
  expect((await screen.findByRole("alert")).textContent).toMatch(expected);
  expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
});

it("retries a failed import refresh without sending the saved confirmation again", async () => {
  vi.mocked(api.confirmImportConceptSuggestions).mockResolvedValue({
    queue: empty,
    results: [{ suggestionId: "high-1", candidateIndex: 0, result: "CONFIRMED" }],
  });
  vi.mocked(api.getQuestionImport).mockRejectedValueOnce(new ApiError(503, {}));
  vi.mocked(api.getImportConceptSuggestions).mockResolvedValueOnce(mixed).mockResolvedValue(empty);
  render(<Harness />);
  fireEvent.click(await screen.findByRole("checkbox", { name: /Đạo hàm/ }));
  fireEvent.click(screen.getByRole("button", { name: "Xác nhận 1 gợi ý" }));
  expect((await screen.findByRole("alert")).textContent).toMatch(/Đã lưu lựa chọn/);
  expect(screen.getByText("Đã lưu")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  await waitFor(() => expect(onImportChange).toHaveBeenCalledWith(refreshed));
  expect(api.confirmImportConceptSuggestions).toHaveBeenCalledTimes(1);
});

it("refreshes the import after a review conflict", async () => {
  vi.mocked(api.reviewImportCandidateConcepts).mockRejectedValueOnce(new ApiError(409, {}));
  render(<Harness />);
  fireEvent.click(await screen.findByRole("button", { name: "Duyệt câu này: Câu 2" }));
  fireEvent.click(screen.getByRole("button", { name: "Lưu khái niệm" }));
  expect(await screen.findByText("Bản nhập đã thay đổi, hãy tải lại.")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  await waitFor(() => expect(onImportChange).toHaveBeenCalledWith(refreshed));
  expect(api.reviewImportCandidateConcepts).toHaveBeenCalledTimes(1);
});

it.each(["importId", "workspaceId", "session"] as const)(
  "ignores a stale response when %s changes",
  async (change) => {
    const stale = deferred<api.ConceptSuggestionQueue>();
    vi.mocked(api.getImportConceptSuggestions)
      .mockReturnValueOnce(stale.value)
      .mockResolvedValueOnce(empty);
    const view = render(<Harness />);
    view.rerender(
      <Harness
        importId={change === "importId" ? "import-2" : "import-1"}
        workspaceId={change === "workspaceId" ? "workspace-2" : "workspace"}
        login={change === "session" ? { ...session, accessToken: "refresh-token" } : session}
      />,
    );
    await screen.findByText("Chưa có gợi ý. Chọn môn rồi bấm Tạo gợi ý.");
    await act(async () => stale.resolve(mixed));
    expect(screen.queryByRole("checkbox")).toBeNull();
  },
);

it("discards a pending confirmation after switching imports", async () => {
  const stale = deferred<api.ConfirmConceptSuggestionsResult>();
  vi.mocked(api.confirmImportConceptSuggestions).mockReturnValueOnce(stale.value);
  vi.mocked(api.getImportConceptSuggestions)
    .mockResolvedValueOnce(mixed)
    .mockResolvedValueOnce(empty);
  const view = render(<Harness />);
  fireEvent.click(await screen.findByRole("button", { name: "Chọn tất cả độ tin cậy cao" }));
  fireEvent.click(screen.getByRole("button", { name: "Xác nhận 2 gợi ý" }));
  view.rerender(<Harness importId="import-2" />);
  await screen.findByText("Chưa có gợi ý. Chọn môn rồi bấm Tạo gợi ý.");
  await act(async () =>
    stale.resolve({
      queue: mixed,
      results: [{ suggestionId: "high-1", candidateIndex: 0, result: "CONFIRMED" }],
    }),
  );
  expect(screen.queryByText("Đã lưu")).toBeNull();
  expect(api.getQuestionImport).not.toHaveBeenCalled();
  expect(onImportChange).not.toHaveBeenCalled();
});
