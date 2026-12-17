// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AssignmentResultsPanel } from "./AssignmentResultsPanel";
import type { AssignmentResults, QuestionFeedback } from "./api";

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  list: vi.fn(),
  detail: vi.fn(),
  release: vi.fn(),
  listFeedback: vi.fn(),
  dismissFeedback: vi.fn(),
  previewRegrade: vi.fn(),
  regrade: vi.fn(),
  listRegrades: vi.fn(),
}));

const session: LoginSession = {
  accessToken: "test-access",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};

vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: "teacher-workspace" } }),
}));
vi.mock("./api", () => ({ assignmentResultsApi: mocks.api }));

const results: AssignmentResults = {
  release: { mode: "AFTER_WINDOW_CLOSE", releasedAt: "2026-12-13T04:00:00Z", releasedBy: null },
  attempts: [
    {
      attemptId: "attempt-1",
      attemptNumber: 1,
      submittedAt: "2026-12-13T02:30:00Z",
      student: { accountId: "stu-1", displayName: "Nguyễn Minh An" },
      scoringStatus: "GRADED",
      autoScore: 6.5,
      maxScore: 10,
      finalScore: 6.5,
    },
  ],
};

const openFeedback: QuestionFeedback = {
  feedbackId: "fb-1",
  attemptId: "attempt-1",
  questionId: "q-3",
  position: 3,
  student: { accountId: "stu-1", displayName: "Nguyễn Minh An" },
  category: "WRONG_ANSWER_KEY",
  comment: "Em nghĩ đáp án đúng là C vì phép tính chia hết cho 3.",
  status: "OPEN",
  createdAt: "2026-12-13T03:15:00Z",
  closedAt: null,
  closeNote: null,
  regradeId: null,
};

const openPanel = () => fireEvent.click(screen.getByRole("button", { name: /Kết quả bài làm/ }));

beforeEach(() => {
  mocks.list.mockReset().mockResolvedValue(results);
  mocks.detail.mockReset();
  mocks.release.mockReset();
  mocks.listFeedback.mockReset().mockResolvedValue({ feedback: [openFeedback] });
  mocks.dismissFeedback.mockReset();
  mocks.previewRegrade.mockReset();
  mocks.regrade.mockReset();
  mocks.listRegrades.mockReset().mockResolvedValue({ regrades: [] });
  mocks.api.mockReset().mockReturnValue({
    listAssignmentResults: mocks.list,
    getAssignmentAttemptResult: mocks.detail,
    releaseAssignmentFeedback: mocks.release,
    listQuestionFeedback: mocks.listFeedback,
    dismissQuestionFeedback: mocks.dismissFeedback,
    previewRegrade: mocks.previewRegrade,
    regrade: mocks.regrade,
    listRegrades: mocks.listRegrades,
  });
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("shows loading, error with retry, and empty state for question feedback", async () => {
  let rejectFirst!: (err: unknown) => void;
  mocks.listFeedback.mockReturnValueOnce(
    new Promise((_, reject) => {
      rejectFirst = reject;
    }),
  );
  mocks.listFeedback.mockResolvedValueOnce({ feedback: [] });

  render(<AssignmentResultsPanel assessmentId="as-1" assignmentId="ag-1" canManage />);
  openPanel();

  expect(await screen.findByText("Đang tải phản hồi câu hỏi…")).toBeTruthy();
  rejectFirst(new Error("network"));

  const feedbackSection = await screen.findByRole("region", { name: "Phản hồi câu hỏi" });
  expect(await within(feedbackSection).findByRole("alert")).toBeTruthy();
  fireEvent.click(within(feedbackSection).getByRole("button", { name: "Thử lại" }));

  expect(await within(feedbackSection).findByText("Chưa có phản hồi câu hỏi.")).toBeTruthy();
});

it("shows forbidden message when question-feedback returns 403", async () => {
  mocks.listFeedback.mockRejectedValueOnce(new ApiError(403, { code: "ACCESS_DENIED" }));

  render(<AssignmentResultsPanel assessmentId="as-1" assignmentId="ag-1" canManage />);
  openPanel();

  const feedbackSection = await screen.findByRole("region", { name: "Phản hồi câu hỏi" });
  expect((await within(feedbackSection).findByRole("alert")).textContent).toContain(
    "Bạn không có quyền xem phản hồi câu hỏi.",
  );
});

it("hides action buttons when canManage is false", async () => {
  render(<AssignmentResultsPanel assessmentId="as-1" assignmentId="ag-1" canManage={false} />);
  openPanel();

  expect(await screen.findByText("Câu 3")).toBeTruthy();
  expect(screen.getByText("Đáp án có thể sai")).toBeTruthy();
  expect(screen.getByText(/Em nghĩ đáp án đúng là C/)).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Xem trước chấm lại" })).toBeNull();
  expect(screen.queryByRole("button", { name: /Bỏ qua/ })).toBeNull();
});

it("dismisses an open feedback with an optional note and handles 409 closed conflict", async () => {
  mocks.dismissFeedback
    .mockRejectedValueOnce(
      new ApiError(409, {
        code: "QUESTION_FEEDBACK_CLOSED",
        detail: "Phản hồi này đã được xử lý.",
      }),
    )
    .mockResolvedValueOnce({
      ...openFeedback,
      status: "DISMISSED",
      closedAt: "2026-12-13T04:00:00Z",
      closeNote: "Đáp án đã đúng theo sách giáo khoa.",
    });

  render(<AssignmentResultsPanel assessmentId="as-1" assignmentId="ag-1" canManage />);
  openPanel();

  fireEvent.click(
    await screen.findByRole("button", { name: /Bỏ qua phản hồi của Nguyễn Minh An/ }),
  );
  const dialog = screen.getByRole("dialog", { name: "Bỏ qua phản hồi Câu 3?" });
  fireEvent.change(within(dialog).getByLabelText("Ghi chú nội bộ (không bắt buộc)"), {
    target: { value: "Đáp án đã đúng theo sách giáo khoa." },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Xác nhận bỏ qua" }));

  expect((await within(dialog).findByRole("alert")).textContent).toContain(
    "Phản hồi này đã được xử lý.",
  );

  fireEvent.click(within(dialog).getByRole("button", { name: "Xác nhận bỏ qua" }));
  expect(await screen.findByText("Đã bỏ qua phản hồi.")).toBeTruthy();
  expect(screen.getByText("Đã bỏ qua")).toBeTruthy();
  expect(screen.getByText("Ghi chú: Đáp án đã đúng theo sách giáo khoa.")).toBeTruthy();
});
