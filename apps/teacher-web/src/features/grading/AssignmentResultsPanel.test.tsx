// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AssignmentResultsPanel } from "./AssignmentResultsPanel";
import type { AssignmentAttemptResult, AssignmentResults, FeedbackRelease } from "./api";

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  list: vi.fn(),
  detail: vi.fn(),
  release: vi.fn(),
  workspaceId: "teacher-workspace",
}));
const session: LoginSession = {
  accessToken: "test-access",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", () => ({ assignmentResultsApi: mocks.api }));

const listing: AssignmentResults = {
  release: { mode: "MANUAL_RELEASE", releasedAt: null, releasedBy: null },
  attempts: [
    {
      attemptId: "attempt-a",
      attemptNumber: 1,
      submittedAt: "2026-12-13T02:30:00Z",
      student: { accountId: "example", displayName: "Minh An" },
      scoringStatus: "PENDING_MANUAL_REVIEW",
      autoScore: 6.5,
      maxScore: 10,
      finalScore: null,
    },
  ],
};
const detail: AssignmentAttemptResult = {
  ...listing.attempts[0]!,
  assignmentId: "assignment-a",
  scoreVersion: 1,
  ruleset: "AUTO_V1",
  items: [
    {
      position: 1,
      questionId: "question-a",
      questionVersion: 1,
      type: "SHORT_ANSWER",
      outcome: "CORRECT",
      score: 1,
      maxScore: 1,
      rawAnswer: { text: "02" },
      normalizedAnswer: "2",
      correctAnswer: { text: "2" },
      gradingGuide: null,
    },
  ],
};
const props = { assessmentId: "assessment-a", assignmentId: "assignment-a" };

const open = () => fireEvent.click(screen.getByRole("button", { name: "Kết quả bài làm" }));

beforeEach(() => {
  mocks.workspaceId = "teacher-workspace";
  mocks.list.mockReset().mockResolvedValue(listing);
  mocks.detail.mockReset().mockResolvedValue(detail);
  mocks.release.mockReset();
  mocks.api.mockReset().mockReturnValue({
    listAssignmentResults: mocks.list,
    getAssignmentAttemptResult: mocks.detail,
    releaseAssignmentFeedback: mocks.release,
    listQuestionFeedback: vi.fn().mockResolvedValue({ feedback: [] }),
    dismissQuestionFeedback: vi.fn(),
    previewRegrade: vi.fn(),
    regrade: vi.fn(),
    listRegrades: vi.fn().mockResolvedValue({ regrades: [] }),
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

it("loads after expansion and opens an authorized detail on demand", async () => {
  render(<AssignmentResultsPanel {...props} canManage />);
  expect(mocks.list).not.toHaveBeenCalled();
  open();
  expect(await screen.findByText("Tạm tính 6,5")).toBeTruthy();
  expect(screen.getByText("Chờ chấm tay")).toBeTruthy();
  expect(
    screen.getByRole("button", { name: "Kết quả bài làm (1)" }).getAttribute("aria-expanded"),
  ).toBe("true");
  expect(mocks.detail).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: /Xem chi tiết bài làm của Minh An/ }));
  const dialog = await screen.findByRole("dialog", { name: "Chi tiết bài làm" });
  expect(await within(dialog).findByText("Bản chuẩn hóa")).toBeTruthy();
  expect(within(dialog).getByText("Đáp án đúng")).toBeTruthy();
  expect(within(dialog).getByText("02")).toBeTruthy();
  expect(mocks.detail).toHaveBeenCalledWith(
    "assessment-a",
    "assignment-a",
    "attempt-a",
    expect.any(AbortSignal),
  );
});

it.each([
  { canManage: false, mode: "MANUAL_RELEASE" },
  { canManage: true, mode: "AFTER_WINDOW_CLOSE" },
] as const)(
  "gates the release action for $mode with canManage=$canManage",
  async ({ canManage, mode }) => {
    mocks.list.mockResolvedValueOnce({ ...listing, release: { ...listing.release, mode } });
    render(<AssignmentResultsPanel {...props} canManage={canManage} />);
    open();
    expect(await screen.findByText("Chưa công bố")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Công bố kết quả" })).toBeNull();
  },
);

it("confirms a release, disables actions while pending and displays the server receipt", async () => {
  let resolve!: (receipt: FeedbackRelease) => void;
  mocks.release.mockReturnValueOnce(
    new Promise<FeedbackRelease>((done) => {
      resolve = done;
    }),
  );
  render(<AssignmentResultsPanel {...props} canManage />);
  open();
  fireEvent.click(await screen.findByRole("button", { name: "Công bố kết quả" }));
  const dialog = screen.getByRole("dialog", { name: "Công bố kết quả?" });
  expect(mocks.release).not.toHaveBeenCalled();
  fireEvent.click(within(dialog).getByRole("button", { name: "Xác nhận công bố" }));
  expect(
    within(dialog).getByRole<HTMLButtonElement>("button", { name: "Đang công bố…" }).disabled,
  ).toBe(true);
  expect(within(dialog).getByRole<HTMLButtonElement>("button", { name: "Hủy" }).disabled).toBe(
    true,
  );
  await act(async () =>
    resolve({ ...listing.release, releasedAt: "2026-12-13T04:00:00Z", releasedBy: "teacher" }),
  );
  expect(await screen.findByText("Đã công bố", { exact: true })).toBeTruthy();
  expect(screen.getByText("11:00 13/12/2026")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Công bố kết quả" })).toBeNull();
  expect(mocks.release).toHaveBeenCalledOnce();
});

it("keeps release available for retry and shows an inline error on failure", async () => {
  mocks.release.mockRejectedValueOnce(new Error("network"));
  render(<AssignmentResultsPanel {...props} canManage />);
  open();
  fireEvent.click(await screen.findByRole("button", { name: "Công bố kết quả" }));
  fireEvent.click(screen.getByRole("button", { name: "Xác nhận công bố" }));
  expect((await screen.findByRole("alert")).textContent).toContain("Không thể công bố kết quả");
  expect(screen.getByRole("button", { name: "Công bố kết quả" })).toBeTruthy();
});

it("handles an empty list and allows retry on a transient list error", async () => {
  mocks.list
    .mockRejectedValueOnce(new Error("network"))
    .mockResolvedValueOnce({ ...listing, attempts: [] });
  render(<AssignmentResultsPanel {...props} canManage />);
  open();
  fireEvent.click(await screen.findByRole("button", { name: "Thử lại" }));
  expect(await screen.findByText("Chưa có học sinh nộp bài.")).toBeTruthy();
});

it("shows forbidden and clears results when the workspace changes", async () => {
  const view = render(<AssignmentResultsPanel {...props} canManage />);
  open();
  expect(await screen.findByText("Minh An")).toBeTruthy();
  mocks.workspaceId = "another-workspace";
  mocks.list.mockRejectedValueOnce(new ApiError(403, { code: "ACCESS_DENIED" }));
  view.rerender(<AssignmentResultsPanel {...props} canManage />);
  expect(screen.queryByText("Minh An")).toBeNull();
  open();
  expect((await screen.findByRole("alert")).textContent).toContain(
    "Bạn không có quyền xem kết quả",
  );
  expect(mocks.api).toHaveBeenLastCalledWith(session, "another-workspace");
});
