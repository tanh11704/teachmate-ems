// @vitest-environment jsdom
import { QuestionModal } from "./QuestionModal";
import { render, screen, fireEvent, waitFor, cleanup, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import type { QuestionImport } from "./api";
import { QuestionImportReview, type ImportEditorProps } from "./QuestionImportReview";
import * as api from "./api";
vi.mock("./QuestionContent", () => ({
  QuestionContent: ({ value }: { value: string }) => <p>{value}</p>,
}));
vi.mock("./useConceptOptions", () => ({
  useConceptOptions: () => ({
    subjects: [],
    selectedSubjectId: null,
    options: [],
    loading: false,
    error: null,
  }),
}));
vi.mock("./api", () => ({
  importFields: ["content", "type", "options", "mediaFormula", "answer", "taxonomy"],
  listQuestionImports: vi.fn(),
  getQuestionImport: vi.fn(),
  getImportConceptSuggestions: vi.fn(),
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
    <>
      <button disabled={props.saveDisabled} onClick={() => void props.onSave(props.initial!)}>
        Lưu từ editor
      </button>
      {props.saveHint}
    </>
  );
}
function setup(onClose?: () => void) {
  const content = (
    <QuestionImportReview
      baseUrl="http://localhost:8080"
      session={{ accessToken: "token" } as LoginSession}
      workspaceId="workspace-1"
      Editor={Editor}
      onSaved={vi.fn()}
    />
  );
  return render(
    onClose ? (
      <QuestionModal label="Nhập từ Word" onClose={onClose}>
        {content}
      </QuestionModal>
    ) : (
      content
    ),
  );
}
beforeEach(() => {
  vi.clearAllMocks();
  HTMLDialogElement.prototype.showModal = function () {
    this.setAttribute("open", "");
  };
  HTMLDialogElement.prototype.close = function () {
    this.removeAttribute("open");
  };
  window.history.replaceState(null, "", "/?importId=import-1");
  vi.mocked(api.listQuestionImports).mockResolvedValue([batch()]);
  vi.mocked(api.getQuestionImport).mockResolvedValue(batch());
  vi.mocked(api.getImportConceptSuggestions).mockResolvedValue({
    modelVersion: "lexical-concept-v1",
    highConfidenceThreshold: 0.9,
    items: [],
  });
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});
describe("DOCX import review", () => {
  it("explains expired retention and offers no retry", async () => {
    const expired = {
      ...batch(),
      status: "EXPIRED" as const,
      sourcePurgedAt: "2026-11-26T03:00:00Z",
    };
    vi.mocked(api.listQuestionImports).mockResolvedValue([expired]);
    vi.mocked(api.getQuestionImport).mockResolvedValue(expired);
    setup();
    await screen.findByText(/Tệp nguồn và ảnh tạm đã hết thời hạn lưu trữ/);
    expect(screen.getAllByText("Đã hết hạn").length).toBeGreaterThan(0);
    expect(screen.queryByRole("button", { name: /Thử lại/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "Tải tài liệu gốc để đối chiếu" })).toBeNull();
  });
  it("disables source downloads after a completed import was purged", async () => {
    const completed = {
      ...batch(),
      status: "COMPLETED" as const,
      sourcePurgedAt: "2026-11-26T03:00:00Z",
    };
    vi.mocked(api.listQuestionImports).mockResolvedValue([completed]);
    vi.mocked(api.getQuestionImport).mockResolvedValue(completed);
    setup();
    const download = await screen.findByRole("button", { name: "Tải tài liệu gốc để đối chiếu" });
    expect((download as HTMLButtonElement).disabled).toBe(true);
  });
  it("shows unknown candidate page locations without displaying page 1", async () => {
    const unknown = batch();
    unknown.candidates = unknown.candidates.map((q) => ({ ...q, pageStart: null, pageEnd: null }));
    vi.mocked(api.listQuestionImports).mockResolvedValue([unknown]);
    vi.mocked(api.getQuestionImport).mockResolvedValue(unknown);
    setup();
    await screen.findByText("Nội dung 1");
    expect(screen.getAllByRole("heading", { name: /^Chưa xác định trang/ })[0]).toBeTruthy();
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
    fireEvent.click(screen.getByRole("button", { name: "Sẵn sàng (1)" }));
    expect(screen.queryByText("Nội dung 1")).toBeNull();
    expect(screen.getByText("Nội dung 2")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Đã loại (1)" }));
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
    fireEvent.click(screen.getByText("Phân loại các câu đã chọn"));
    fireEvent.change(screen.getByLabelText("Môn học hàng loạt"), { target: { value: "toan-12" } });
    fireEvent.change(screen.getByLabelText("Khái niệm hàng loạt"), { target: { value: "Số học" } });
    fireEvent.click(screen.getByRole("button", { name: "Gán phân loại" }));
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
    await screen.findByText("a.docx");
    expect(screen.getByText("Đã nhận")).toBeTruthy();
    expect(screen.getByText("IMPORT_QUOTA_EXCEEDED")).toBeTruthy();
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

describe("page review interactions", () => {
  it("opens a side-by-side review and requires explicit verification, resets it on navigation", async () => {
    setup();
    await screen.findByText("Nội dung 1");
    fireEvent.click(screen.getByRole("button", { name: "Duyệt câu 1" }));
    expect(screen.getByRole("dialog", { name: "Duyệt câu 1" })).toBeTruthy();
    expect(screen.getByText("Bản gốc")).toBeTruthy();
    expect(screen.getByText("Còn 6 trường chưa xác minh")).toBeTruthy();
    expect(
      (screen.getByRole("button", { name: "Lưu từ editor" }) as HTMLButtonElement).disabled,
    ).toBe(true);
    expect(screen.queryByText("Tôi xác nhận giữ bản trùng nếu được phát hiện")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Đã kiểm tra tất cả" }));
    expect(
      (screen.getByRole("button", { name: "Lưu từ editor" }) as HTMLButtonElement).disabled,
    ).toBe(false);
    fireEvent.click(screen.getByRole("button", { name: "Câu sau" }));
    expect(screen.getByRole("dialog", { name: "Duyệt câu 2" })).toBeTruthy();
    expect(screen.getByText("Còn 6 trường chưa xác minh")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Câu trước" }));
    expect(screen.getByRole("dialog", { name: "Duyệt câu 1" })).toBeTruthy();
  });
  it("combines page and status filters and selects only filtered pending questions", async () => {
    const b = batch();
    b.candidates[1].pageStart = 2;
    vi.mocked(api.listQuestionImports).mockResolvedValue([b]);
    vi.mocked(api.getQuestionImport).mockResolvedValue(b);
    setup();
    await screen.findByText("Nội dung 1");
    fireEvent.click(screen.getByRole("button", { name: "Trang 2 (ước lượng) (1 câu)" }));
    expect(screen.queryByText("Nội dung 1")).toBeNull();
    expect(screen.getByText("Nội dung 2")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Chọn tất cả câu đang lọc" }));
    expect((screen.getByLabelText("Chọn câu 2") as HTMLInputElement).checked).toBe(true);
    expect(screen.getByText("Đã chọn 1 câu")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Cần xử lý (1)" }));
    expect(screen.queryByText("Nội dung 2")).toBeNull();
  });
  it("does not discard until confirmed and supports cancellation", async () => {
    vi.mocked(api.discardImportedQuestion).mockResolvedValue(batch());
    setup();
    await screen.findByText("Nội dung 1");
    fireEvent.click(screen.getByRole("button", { name: "Loại câu 1" }));
    expect(api.discardImportedQuestion).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));
    expect(api.discardImportedQuestion).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Loại câu 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận loại câu" }));
    await waitFor(() =>
      expect(api.discardImportedQuestion).toHaveBeenCalledWith(
        expect.anything(),
        expect.anything(),
        "workspace-1",
        "import-1",
        0,
      ),
    );
  });
  it("uploads dropped files and shows progress checkpoint", async () => {
    const b = {
      ...batch(),
      status: "PROCESSING" as const,
      checkpoint: '{"stage":"READING","blockIndex":50}',
    };
    vi.mocked(api.getQuestionImport).mockResolvedValue(b);
    vi.mocked(api.listQuestionImports).mockResolvedValue([b]);
    vi.mocked(api.extractQuestions).mockResolvedValue(b);
    setup();
    await screen.findByText("Đang đọc tài liệu (khối 50)…");
    fireEvent.drop(screen.getByText("Kéo thả tệp .docx vào đây").parentElement!, {
      dataTransfer: { files: [new File(["word"], "drop.docx")] },
    });
    await screen.findByText("drop.docx");
    expect(screen.getByText("Đã nhận")).toBeTruthy();
  });
});

it("requires duplicate acknowledgement and sends explicit field verification on save", async () => {
  const duplicate = batch();
  duplicate.candidates[0].duplicateOf = "00000000-0000-4000-8000-000000000001";
  vi.mocked(api.getQuestionImport).mockResolvedValue(duplicate);
  vi.mocked(api.listQuestionImports).mockResolvedValue([duplicate]);
  vi.mocked(api.verifyImportedQuestion).mockResolvedValue({ id: "saved" } as api.Question);
  setup();
  await screen.findByText("Nội dung 1");
  fireEvent.click(screen.getByRole("button", { name: "Duyệt câu 1" }));
  const dialog = within(screen.getByRole("dialog", { name: "Duyệt câu 1" }));
  expect(dialog.getByRole("link", { name: "Xem câu bị trùng" }).getAttribute("href")).toBe(
    "/questions?questionId=00000000-0000-4000-8000-000000000001",
  );
  fireEvent.click(dialog.getByRole("button", { name: "Đã kiểm tra tất cả" }));
  expect(
    (dialog.getByRole("button", { name: "Lưu từ editor" }) as HTMLButtonElement).disabled,
  ).toBe(true);
  fireEvent.click(dialog.getByLabelText("Tôi xác nhận giữ bản trùng nếu được phát hiện"));
  fireEvent.click(dialog.getByRole("button", { name: "Lưu từ editor" }));
  await waitFor(() =>
    expect(api.verifyImportedQuestion).toHaveBeenCalledWith(
      expect.anything(),
      expect.anything(),
      "workspace-1",
      "import-1",
      0,
      expect.objectContaining({ visibility: "PRIVATE" }),
      api.importFields,
      true,
    ),
  );
});

it("cancels native discard confirmation on Escape without closing the import workspace", async () => {
  const close = vi.fn();
  setup(close);
  await screen.findByText("Nội dung 1");
  fireEvent.click(screen.getByRole("button", { name: "Loại câu 1" }));
  const confirmation = screen.getByRole("dialog", { name: "Loại câu 1?" });
  fireEvent.keyDown(confirmation, { key: "Escape" });
  expect(close).not.toHaveBeenCalled();
  // jsdom does not synthesize the browser's native cancel default action.
  fireEvent(confirmation, new Event("cancel", { cancelable: true }));
  await waitFor(() => expect(screen.queryByRole("dialog", { name: "Loại câu 1?" })).toBeNull());
  expect(screen.getByRole("dialog", { name: "Nhập từ Word" })).toBeTruthy();
  expect(api.discardImportedQuestion).not.toHaveBeenCalled();
});

it("navigates in the visible page order, retains navigation focus and advances after saving", async () => {
  const source = batch();
  source.candidates[0].pageStart = 2;
  source.candidates[1].pageStart = 1;
  vi.mocked(api.listQuestionImports).mockResolvedValue([source]);
  vi.mocked(api.getQuestionImport).mockResolvedValue(source);
  setup();
  await screen.findByText("Nội dung 1");
  fireEvent.click(screen.getByRole("button", { name: "Duyệt câu 2" }));
  const next = screen.getByRole("button", { name: "Câu sau" });
  next.focus();
  fireEvent.click(next);
  expect(screen.getByRole("dialog", { name: "Duyệt câu 1" })).toBeTruthy();
  expect(document.activeElement).toBe(next);
  fireEvent.click(screen.getByRole("button", { name: "Câu trước" }));
  const updated = structuredClone(source);
  updated.candidates[1].status = "VERIFIED";
  vi.mocked(api.getQuestionImport).mockResolvedValue(updated);
  vi.mocked(api.verifyImportedQuestion).mockResolvedValue({ id: "saved" } as api.Question);
  fireEvent.click(screen.getByRole("button", { name: "Đã kiểm tra tất cả" }));
  fireEvent.click(screen.getByRole("button", { name: "Lưu từ editor" }));
  await screen.findByRole("dialog", { name: "Duyệt câu 1" });
  expect(screen.getByText("Còn 6 trường chưa xác minh")).toBeTruthy();
});

it("shows pending bulk labels and disables actions until completion", async () => {
  const source = batch();
  source.candidates[0].unresolved = [];
  vi.mocked(api.getQuestionImport).mockResolvedValue(source);
  vi.mocked(api.listQuestionImports).mockResolvedValue([source]);
  let finish!: (batch: QuestionImport) => void;
  vi.mocked(api.assignImportTaxonomy).mockReturnValue(
    new Promise((resolve) => {
      finish = resolve;
    }),
  );
  setup();
  await screen.findByText("Nội dung 1");
  fireEvent.click(screen.getByLabelText("Chọn câu 1"));
  fireEvent.click(screen.getByText("Phân loại các câu đã chọn"));
  fireEvent.change(screen.getByLabelText("Môn học hàng loạt"), { target: { value: "Toán" } });
  fireEvent.change(screen.getByLabelText("Khái niệm hàng loạt"), { target: { value: "Số học" } });
  fireEvent.click(screen.getByRole("button", { name: "Gán phân loại" }));
  expect(screen.getByRole("button", { name: "Đang gán…" }).matches(":disabled")).toBe(true);
  finish(source);
  await screen.findByRole("button", { name: "Gán phân loại" });
  let verify!: (results: api.BulkImportResult[]) => void;
  vi.mocked(api.verifyImportedQuestions).mockReturnValue(
    new Promise((resolve) => {
      verify = resolve;
    }),
  );
  fireEvent.click(screen.getByRole("button", { name: "Xác minh 1 câu sẵn sàng" }));
  expect(screen.getByRole("button", { name: "Đang xác minh…" }).matches(":disabled")).toBe(true);
  verify([{ index: 0, result: "VERIFIED", questionId: "saved" }]);
  await screen.findByText("Câu 1: Đã xác minh");
});

it("opens a non-pending duplicate as read-only without verification gates", async () => {
  const source = batch();
  source.candidates[0].status = "VERIFIED";
  source.candidates[1].duplicateOf = "candidate:0";
  vi.mocked(api.getQuestionImport).mockResolvedValue(source);
  vi.mocked(api.listQuestionImports).mockResolvedValue([source]);
  setup();
  await screen.findByText("Nội dung 1");
  expect(screen.getByText(/Trùng câu 1 trong bản nhập này/)).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Duyệt câu 2" }));
  fireEvent.click(screen.getByRole("button", { name: "Xem câu trùng trong bản nhập" }));
  const dialog = within(screen.getByRole("dialog", { name: "Duyệt câu 1" }));
  expect(dialog.getByText("Câu này đã xác minh và lưu. Chỉ xem lại.")).toBeTruthy();
  expect((dialog.getByRole("button", { name: "Câu trước" }) as HTMLButtonElement).disabled).toBe(
    true,
  );
  expect((dialog.getByRole("button", { name: "Câu sau" }) as HTMLButtonElement).disabled).toBe(
    true,
  );
  expect(dialog.queryByRole("button", { name: "Lưu từ editor" })).toBeNull();
  expect(dialog.queryByText(/trường chưa xác minh/)).toBeNull();
});

it.each(["QUEUED", "PROCESSING"] as const)(
  "shows a processing panel without premature review controls (%s)",
  async (status) => {
    const source = {
      ...batch(),
      status,
      candidates: [],
      checkpoint: '{"stage":"READING","blockIndex":50}',
    };
    vi.mocked(api.getQuestionImport).mockResolvedValue(source);
    vi.mocked(api.listQuestionImports).mockResolvedValue([source]);
    setup();
    await screen.findByRole("button", {
      name: `exam.docx · ${status === "QUEUED" ? "Đang chờ" : "Đang xử lý"}`,
    });
    expect(screen.queryByRole("progressbar", { name: "Tiến độ duyệt" })).toBeNull();
    expect(screen.queryByText(/Đã duyệt 0\/0/)).toBeNull();
    expect(screen.queryByRole("button", { name: "Tải tài liệu gốc để đối chiếu" })).toBeNull();
  },
);

it("hides load more after a short final page without discarding earlier batches", async () => {
  const first = Array.from({ length: 20 }, (_, i) => ({
    ...batch(),
    id: `import-${i + 1}`,
    fileName: `exam-${i + 1}.docx`,
  }));
  vi.mocked(api.getQuestionImport).mockResolvedValue(first[0]);
  vi.mocked(api.listQuestionImports)
    .mockResolvedValueOnce(first)
    .mockResolvedValueOnce([{ ...batch(), id: "last", fileName: "last.docx" }]);
  setup();
  fireEvent.click(await screen.findByRole("button", { name: "Xem thêm bản nhập" }));
  await screen.findByRole("button", { name: "last.docx · Cần duyệt" });
  expect(screen.queryByRole("button", { name: "Xem thêm bản nhập" })).toBeNull();
  expect(screen.getByRole("button", { name: "exam-1.docx · Cần duyệt" })).toBeTruthy();
});

it("highlights drag-over and explains why a busy drop is not accepted", async () => {
  let finish!: (b: QuestionImport) => void;
  vi.mocked(api.extractQuestions).mockReturnValue(
    new Promise((resolve) => {
      finish = resolve;
    }),
  );
  setup();
  await screen.findByText("Nội dung 1");
  const zone = screen.getByRole("group", { name: "Khu vực tải tệp Word" });
  fireEvent.dragOver(zone);
  expect(screen.getByText("Thả tệp Word để tải lên.")).toBeTruthy();
  fireEvent.dragLeave(zone);
  expect(screen.getByText("Kéo thả tệp .docx vào đây")).toBeTruthy();
  fireEvent.drop(zone, { dataTransfer: { files: [new File(["word"], "drop.docx")] } });
  await waitFor(() => expect(zone.getAttribute("aria-disabled")).toBe("true"));
  fireEvent.drop(zone, { dataTransfer: { files: [new File(["word"], "second.docx")] } });
  expect(screen.getAllByText("Đang xử lý tệp, vui lòng đợi.").length).toBeGreaterThan(0);
  expect(api.extractQuestions).toHaveBeenCalledTimes(1);
  finish(batch());
  await screen.findByText("drop.docx");
});
