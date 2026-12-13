// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AssignmentResultsPanel } from "./AssignmentResultsPanel";
import type { AssignmentResults, QuestionFeedback, RegradePreview, RegradeReceipt } from "./api";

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

const initialResults: AssignmentResults = {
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
    {
      attemptId: "attempt-2",
      attemptNumber: 1,
      submittedAt: "2026-12-13T02:35:00Z",
      student: { accountId: "stu-2", displayName: "Trần Thu Hà" },
      scoringStatus: "GRADED",
      autoScore: 8,
      maxScore: 10,
      finalScore: 8,
    },
  ],
};

const refreshedResults: AssignmentResults = {
  ...initialResults,
  attempts: [
    { ...initialResults.attempts[0]!, autoScore: 7.5, finalScore: 7.5 },
    initialResults.attempts[1]!,
  ],
};

const feedbackItem: QuestionFeedback = {
  feedbackId: "fb-1",
  attemptId: "attempt-1",
  questionId: "q-3",
  position: 3,
  student: { accountId: "stu-1", displayName: "Nguyễn Minh An" },
  category: "WRONG_ANSWER_KEY",
  comment: "Đáp án đúng phải là C.",
  status: "OPEN",
  createdAt: "2026-12-13T03:00:00Z",
  closedAt: null,
  closeNote: null,
  regradeId: null,
};

const preview: RegradePreview = {
  questionId: "q-3",
  fromVersion: 1,
  toVersion: 3,
  oldKey: { choiceKey: "A" },
  newKey: { choiceKey: "C" },
  affectedCount: 2,
  changedCount: 1,
  unchangedCount: 1,
  attempts: [
    {
      attemptId: "attempt-1",
      student: { accountId: "stu-1", displayName: "Nguyễn Minh An" },
      oldScore: 6.5,
      newScore: 7.5,
      oldStatus: "GRADED",
      newStatus: "GRADED",
      changed: true,
    },
    {
      attemptId: "attempt-2",
      student: { accountId: "stu-2", displayName: "Trần Thu Hà" },
      oldScore: 8,
      newScore: 8,
      oldStatus: "GRADED",
      newStatus: "GRADED",
      changed: false,
    },
  ],
};

const receipt: RegradeReceipt = {
  regradeId: "rg-1",
  assignmentId: "ag-1",
  publicationId: "pub-1",
  questionId: "q-3",
  fromVersion: 1,
  toVersion: 3,
  reason: "Cập nhật đáp án đúng là C theo tổ bộ môn.",
  actorId: "teacher",
  createdAt: "2026-12-13T04:10:00Z",
  affectedCount: 2,
  changedCount: 1,
  unchangedCount: 1,
};

const openPanel = () => fireEvent.click(screen.getByRole("button", { name: /Kết quả bài làm/ }));

beforeEach(() => {
  mocks.list.mockReset().mockResolvedValue(initialResults);
  mocks.detail.mockReset();
  mocks.release.mockReset();
  mocks.listFeedback.mockReset().mockResolvedValue({ feedback: [feedbackItem] });
  mocks.dismissFeedback.mockReset();
  mocks.previewRegrade.mockReset().mockResolvedValue(preview);
  mocks.regrade.mockReset().mockResolvedValue(receipt);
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

it("previews, requires reason, shows pending state, succeeds and refreshes results", async () => {
  let resolveRegrade!: (value: RegradeReceipt) => void;
  mocks.regrade.mockReturnValueOnce(
    new Promise<RegradeReceipt>((resolve) => {
      resolveRegrade = resolve;
    }),
  );
  mocks.list.mockResolvedValueOnce(initialResults).mockResolvedValueOnce(refreshedResults);
  mocks.listFeedback.mockResolvedValueOnce({ feedback: [feedbackItem] }).mockResolvedValueOnce({
    feedback: [{ ...feedbackItem, status: "RESOLVED", regradeId: "rg-1" }],
  });

  render(<AssignmentResultsPanel assessmentId="as-1" assignmentId="ag-1" canManage />);
  openPanel();

  fireEvent.click(await screen.findByRole("button", { name: "Xem trước chấm lại" }));
  const dialog = screen.getByRole("dialog", { name: "Chấm lại Câu 3" });

  expect(
    within(dialog).getByText(/Đáp án đã sửa sẽ dùng để chấm các bài nộp mới ở mọi lớp/),
  ).toBeTruthy();

  const confirmBtn = within(dialog).getByRole<HTMLButtonElement>("button", {
    name: "Chấm lại 0 bài",
  });
  expect(confirmBtn.disabled).toBe(true);

  fireEvent.change(within(dialog).getByLabelText("Phiên bản đáp án mới"), {
    target: { value: "3" },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Xem trước" }));

  expect(await within(dialog).findByText("Đáp án cũ (v1)")).toBeTruthy();
  expect(within(dialog).getByText("Đáp án mới (v3)")).toBeTruthy();
  expect(within(dialog).getByText("6,5 → 7,5")).toBeTruthy();
  expect(within(dialog).getByText("8 → 8")).toBeTruthy();
  expect(within(dialog).getByText("Không đổi")).toBeTruthy();

  const readyConfirm = within(dialog).getByRole<HTMLButtonElement>("button", {
    name: "Chấm lại 1 bài",
  });
  expect(readyConfirm.disabled).toBe(true);

  fireEvent.change(within(dialog).getByLabelText("Lý do chấm lại"), {
    target: { value: "Cập nhật đáp án đúng là C theo tổ bộ môn." },
  });
  expect(readyConfirm.disabled).toBe(false);

  fireEvent.click(readyConfirm);
  expect(
    within(dialog).getByRole<HTMLButtonElement>("button", { name: "Đang chấm lại…" }).disabled,
  ).toBe(true);

  await act(async () => resolveRegrade(receipt));
  expect((await within(dialog).findByRole("status")).textContent).toContain(
    "Đã chấm lại 1 bài; 1 bài không đổi.",
  );
  expect(await screen.findByText("7,5/10")).toBeTruthy();
  expect(screen.getByText("Đã xử lý")).toBeTruthy();
});

it("displays Vietnamese 422, 409 and 403 error messages in RegradeDialog", async () => {
  mocks.previewRegrade.mockRejectedValueOnce(
    new ApiError(422, {
      code: "REGRADE_KEY_INCOMPATIBLE",
      detail: "Đáp án mới không cùng loại hoặc cùng các phương án với câu đã phát hành.",
    }),
  );
  mocks.regrade
    .mockRejectedValueOnce(
      new ApiError(409, {
        code: "ATTEMPT_CONFLICT",
        detail: "Đang có xung đột xử lý bài làm.",
      }),
    )
    .mockRejectedValueOnce(new ApiError(403, { code: "ACCESS_DENIED" }));

  render(<AssignmentResultsPanel assessmentId="as-1" assignmentId="ag-1" canManage />);
  openPanel();

  fireEvent.click(await screen.findByRole("button", { name: "Xem trước chấm lại" }));
  const dialog = screen.getByRole("dialog", { name: "Chấm lại Câu 3" });

  fireEvent.change(within(dialog).getByLabelText("Phiên bản đáp án mới"), {
    target: { value: "2" },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Xem trước" }));
  expect((await within(dialog).findByRole("alert")).textContent).toContain(
    "Đáp án mới không cùng loại hoặc cùng các phương án với câu đã phát hành.",
  );

  fireEvent.change(within(dialog).getByLabelText("Phiên bản đáp án mới"), {
    target: { value: "3" },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Xem trước" }));
  await within(dialog).findByText("Đáp án mới (v3)");

  fireEvent.change(within(dialog).getByLabelText("Lý do chấm lại"), {
    target: { value: "Cập nhật đáp án" },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Chấm lại 1 bài" }));
  expect((await within(dialog).findByRole("alert")).textContent).toContain(
    "Đang có xung đột xử lý bài làm.",
  );

  fireEvent.click(within(dialog).getByRole("button", { name: "Chấm lại 1 bài" }));
  expect((await within(dialog).findByRole("alert")).textContent).toContain(
    "Bạn không có quyền chấm lại bài làm.",
  );
});
