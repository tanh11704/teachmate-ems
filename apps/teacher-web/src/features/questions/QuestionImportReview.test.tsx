// @vitest-environment jsdom
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react";
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import type { QuestionImport } from "./api";
import { QuestionImportReview, type ImportEditorProps } from "./QuestionImportReview";
import * as api from "./api";
vi.mock("./QuestionContent", () => ({
  QuestionContent: ({ value }: { value: string }) => <p>{value}</p>,
}));
vi.mock("./api", () => ({
  importFields: ["content", "type", "options", "mediaFormula", "answer", "taxonomy"],
  listQuestionImports: vi.fn(),
  getQuestionImport: vi.fn(),
  extractQuestions: vi.fn(),
  verifyImportedQuestion: vi.fn(),
  verifyImportedQuestions: vi.fn(),
  assignImportTaxonomy: vi.fn(),
  discardImportedQuestion: vi.fn(),
  retryQuestionImport: vi.fn(),
  downloadImportSource: vi.fn(),
}));
const batch = (): QuestionImport => ({
  id: "import-1",
  fileName: "exam.docx",
  extractorVersion: "docx-parser-v1",
  status: "REVIEW_REQUIRED",
  errorCode: null,
  attempts: 1,
  manualRetries: 0,
  pageCount: 2,
  pageEstimated: true,
  subject: "toan-12",
  createdAt: "2026-11-08T01:00:00Z",
  updatedAt: "2026-11-08T01:00:00Z",
  checkpoint: "{}",
  candidates: [0, 1, 2].map((i) => ({
    content: `Nội dung ${i + 1}`,
    type: "SHORT_ANSWER",
    answerItems: [],
    shortAnswer: "4",
    shortAnswerMaxLength: 4,
    gradingGuide: null,
    subject: "toan-12",
    expectedTimeSeconds: 60,
    cognitiveLevel: i === 0 ? null : "NHAN_BIET",
    concepts: i === 0 ? [] : ["Số học"],
    confidence: {
      content: 0.95,
      type: 0.95,
      options: 0.95,
      mediaFormula: 0.95,
      answer: 0.95,
      taxonomy: 0.5,
    },
    unresolved: i === 0 ? ["taxonomy"] : [],
    duplicateOf: null,
    savedQuestionId: null,
    sourceRef: `III:${i + 1}`,
    section: "III",
    pageStart: 1,
    pageEnd: 2,
    pageEstimated: true,
    status: i === 2 ? "DISCARDED" : "PENDING",
  })),
});
function Editor(props: ImportEditorProps) {
  return (
    <button disabled={props.saveDisabled} onClick={() => void props.onSave(props.initial!)}>
      Lưu từ editor
    </button>
  );
}
function setup() {
  return render(
    <QuestionImportReview
      baseUrl="http://localhost:8080"
      session={{ accessToken: "token" } as LoginSession}
      workspaceId="workspace-1"
      Editor={Editor}
      onSaved={vi.fn()}
    />,
  );
}
beforeEach(() => {
  vi.clearAllMocks();
  window.history.replaceState(null, "", "/?importId=import-1");
  vi.mocked(api.listQuestionImports).mockResolvedValue([batch()]);
  vi.mocked(api.getQuestionImport).mockResolvedValue(batch());
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});
describe("DOCX import review", () => {
  it("shows unknown candidate page locations without displaying page 1", async () => {
    const unknown = batch();
    unknown.candidates = unknown.candidates.map((q) => ({ ...q, pageStart: null, pageEnd: null }));
    vi.mocked(api.listQuestionImports).mockResolvedValue([unknown]);
    vi.mocked(api.getQuestionImport).mockResolvedValue(unknown);
    setup();
    await screen.findByText("Nội dung 1");
    expect(screen.getAllByText(/Chưa xác định vị trí trang/)).toHaveLength(3);
    expect(screen.queryByText(/Trang 1–1/)).toBeNull();
  });
  it("explains the dedicated image limit failure", async () => {
    const failed = {
      ...batch(),
      status: "FAILED" as const,
      errorCode: "TOO_MANY_IMAGES",
      candidates: [],
    };
    vi.mocked(api.listQuestionImports).mockResolvedValue([failed]);
    vi.mocked(api.getQuestionImport).mockResolvedValue(failed);
    setup();
    await screen.findByText("Tệp chứa hơn 50 ảnh. Hãy chia nhỏ tài liệu.");
  });

  it("filters unresolved, ready and discarded candidates", async () => {
    setup();
    await screen.findByText("Nội dung 1");
    fireEvent.change(screen.getByLabelText("Lọc câu"), { target: { value: "ready" } });
    expect(screen.queryByText("Nội dung 1")).toBeNull();
    expect(screen.getByText("Nội dung 2")).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Lọc câu"), { target: { value: "DISCARDED" } });
    expect(screen.getByText("Nội dung 3")).toBeTruthy();
    expect(screen.queryByText("Nội dung 2")).toBeNull();
  });
  it("assigns taxonomy and shows individual bulk outcomes", async () => {
    const resolved = batch();
    resolved.candidates[0] = {
      ...resolved.candidates[0],
      cognitiveLevel: "NHAN_BIET",
      concepts: ["Số học"],
      unresolved: [],
    };
    vi.mocked(api.assignImportTaxonomy).mockResolvedValue(resolved);
    vi.mocked(api.verifyImportedQuestions).mockResolvedValue([
      { index: 0, result: "VERIFIED", questionId: "q1" },
      { index: 1, result: "FAILED", questionId: null },
    ]);
    setup();
    await screen.findByText("Nội dung 1");
    fireEvent.click(screen.getByLabelText("Chọn câu 1"));
    fireEvent.click(screen.getByLabelText("Chọn câu 2"));
    fireEvent.change(screen.getByLabelText("Môn học hàng loạt"), { target: { value: "toan-12" } });
    fireEvent.change(screen.getByLabelText("Concept hàng loạt"), { target: { value: "Số học" } });
    fireEvent.click(screen.getByRole("button", { name: "Gán taxonomy" }));
    await waitFor(() =>
      expect(api.assignImportTaxonomy).toHaveBeenCalledWith(
        expect.anything(),
        expect.anything(),
        "workspace-1",
        "import-1",
        {
          candidateIndexes: [0, 1],
          subject: "toan-12",
          cognitiveLevel: "NHAN_BIET",
          concepts: ["Số học"],
        },
      ),
    );
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Xác minh 2 câu sẵn sàng" })).toBeTruthy(),
    );
    fireEvent.click(screen.getByRole("button", { name: "Xác minh 2 câu sẵn sàng" }));
    await screen.findByText("Câu 1: Đã xác minh");
    expect(screen.getByText("Câu 2: Không lưu được; hãy duyệt riêng")).toBeTruthy();
  });
  it("retries failed imports and displays the error code message", async () => {
    const failed = { ...batch(), status: "FAILED" as const, errorCode: "TIMEOUT", candidates: [] };
    vi.mocked(api.listQuestionImports).mockResolvedValue([failed]);
    vi.mocked(api.getQuestionImport).mockResolvedValue(failed);
    vi.mocked(api.retryQuestionImport).mockResolvedValue({
      ...failed,
      status: "QUEUED",
      manualRetries: 1,
      errorCode: null,
    });
    setup();
    await screen.findByText("Xử lý quá thời gian cho phép.");
    fireEvent.click(screen.getByRole("button", { name: "Thử lại (0/3)" }));
    await waitFor(() =>
      expect(api.retryQuestionImport).toHaveBeenCalledWith(
        expect.anything(),
        expect.anything(),
        "workspace-1",
        "import-1",
      ),
    );
    await screen.findByRole("button", { name: "exam.docx · Đang chờ" });
  });
  it("uploads multiple DOCX files and preserves per-file errors", async () => {
    vi.mocked(api.extractQuestions)
      .mockResolvedValueOnce({ ...batch(), id: "new", status: "QUEUED", candidates: [] })
      .mockRejectedValueOnce(new Error("IMPORT_QUOTA_EXCEEDED"));
    setup();
    await screen.findByText("Nội dung 1");
    const input = screen.getByLabelText("Tài liệu Word");
    expect(input.getAttribute("accept")).toBe(".docx");
    expect(input.hasAttribute("multiple")).toBe(true);
    fireEvent.change(input, {
      target: { files: [new File(["word"], "a.docx"), new File(["word"], "b.docx")] },
    });
    await screen.findByText("a.docx: Đã nhận");
    expect(screen.getByText("b.docx: IMPORT_QUOTA_EXCEEDED")).toBeTruthy();
    expect(api.extractQuestions).toHaveBeenCalledTimes(2);
  });
  it("rejects more than twenty files before calling upload", async () => {
    setup();
    await screen.findByText("Nội dung 1");
    fireEvent.change(screen.getByLabelText("Tài liệu Word"), {
      target: { files: Array.from({ length: 21 }, (_, i) => new File(["x"], `${i}.docx`)) },
    });
    await screen.findByText("Chọn tối đa 20 tệp mỗi lần.");
    expect(api.extractQuestions).not.toHaveBeenCalled();
  });
});
