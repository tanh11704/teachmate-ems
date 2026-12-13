// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { StudentAttemptResult, StudentItemResult } from "./api";
import { AttemptResultPage } from "./AttemptResultPage";

const session: LoginSession = {
  accessToken: "test-access",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "student",
    email: "student@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "student-workspace",
        workspaceName: "Cá nhân",
        workspaceType: "PERSONAL",
        roles: ["STUDENT"],
        permissions: ["ASSESSMENT_TAKE"],
      },
    ],
  },
};
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: () => ({ session }) }));

const fetchResult = vi.fn();
const item: StudentItemResult = {
  position: 1,
  questionId: "q1",
  type: "SHORT_ANSWER",
  content: "Tính một nửa của ba.",
  options: [],
  studentAnswer: { text: "1,50" },
  outcome: "CORRECT",
  score: 1,
  maxScore: 1,
  correctAnswer: { text: "1,5" },
};
const result: StudentAttemptResult = {
  attemptId: "attempt-a",
  assignmentId: "assignment-a",
  title: "Ôn tập phân số",
  assessmentType: "HOMEWORK",
  attemptNumber: 2,
  submittedAt: "2026-12-13T02:30:00Z",
  scoringStatus: "GRADED",
  feedback: {
    available: true,
    releaseMode: "AFTER_WINDOW_CLOSE",
    detailLevel: "FULL_EXPLANATION",
    lockedReason: null,
  },
  score: { total: 7.5, max: 10 },
  items: [item],
};

function openResult() {
  render(
    <MemoryRouter initialEntries={["/attempts/attempt-a/result"]}>
      <Routes>
        <Route path="/attempts/:attemptId/result" element={<AttemptResultPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

function respond(data: StudentAttemptResult) {
  fetchResult.mockResolvedValueOnce(Response.json({ success: true, data }));
}

beforeEach(() => {
  vi.stubEnv("VITE_API_BASE_URL", "https://api.example.test");
  vi.stubGlobal("fetch", fetchResult.mockReset());
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

it("shows only the receipt when manual review is pending", async () => {
  respond({
    ...result,
    scoringStatus: "PENDING_MANUAL_REVIEW",
    feedback: {
      ...result.feedback,
      available: false,
      detailLevel: null,
      lockedReason: "PENDING_MANUAL_REVIEW",
    },
  });
  openResult();
  expect(await screen.findByRole("heading", { name: "Đang chờ giáo viên chấm" })).toBeTruthy();
  expect(screen.getByText("09:30 13/12/2026")).toBeTruthy();
  expect(screen.queryByRole("region", { name: "Tổng điểm" })).toBeNull();
  expect(screen.queryByText("Đáp án đúng")).toBeNull();
  expect(fetchResult.mock.calls[0]?.[0]).toBe(
    "https://api.example.test/api/v1/attempts/attempt-a/result",
  );
  expect(new Headers(fetchResult.mock.calls[0]?.[1].headers).get("X-Tenant-Id")).toBe(
    "student-workspace",
  );
});

it("explains why a graded result is still locked", async () => {
  respond({
    ...result,
    feedback: {
      available: false,
      releaseMode: "MANUAL_RELEASE",
      detailLevel: null,
      lockedReason: "NOT_RELEASED",
    },
    score: undefined,
    items: undefined,
  });
  openResult();
  expect(await screen.findByRole("heading", { name: "Chưa công bố kết quả" })).toBeTruthy();
  expect(screen.getByText(/giáo viên công bố/)).toBeTruthy();
  expect(screen.queryByText("Kết quả từng câu")).toBeNull();
});

it.each(["SCORE_ONLY", "SCORE_AND_CORRECTNESS", "FULL_EXPLANATION"] as const)(
  "renders the API detail level %s",
  async (level) => {
    respond({ ...result, feedback: { ...result.feedback, detailLevel: level } });
    openResult();
    expect(await screen.findByRole("region", { name: "Tổng điểm" })).toBeTruthy();
    expect(screen.getByText("7,5")).toBeTruthy();
    expect(Boolean(screen.queryByText("Kết quả từng câu"))).toBe(level !== "SCORE_ONLY");
    expect(Boolean(screen.queryByText("1,50"))).toBe(level !== "SCORE_ONLY");
    expect(Boolean(screen.queryByText("Đáp án đúng"))).toBe(level === "FULL_EXPLANATION");
    expect(Boolean(screen.queryByText("1,5"))).toBe(level === "FULL_EXPLANATION");
    expect(Boolean(screen.queryByRole("button", { name: "Báo lỗi câu hỏi 1" }))).toBe(
      level !== "SCORE_ONLY",
    );
  },
);

it.each([
  { status: 404, code: "ATTEMPT_NOT_FOUND", message: "Không tìm thấy kết quả bài làm." },
  { status: 403, code: "ACCESS_DENIED", message: "Bạn không có quyền xem kết quả bài làm này." },
  { status: 409, code: "ATTEMPT_NOT_SUBMITTED", message: "Bài làm chưa được nộp." },
])("handles an API failure with status $status", async ({ status, code, message }) => {
  fetchResult.mockResolvedValueOnce(Response.json({ code }, { status }));
  openResult();
  expect((await screen.findByRole("alert")).textContent).toContain(message);
  expect(screen.queryByRole("region", { name: "Tổng điểm" })).toBeNull();
});

it("allows retry after a transient read error", async () => {
  fetchResult.mockRejectedValueOnce(new Error("network"));
  respond(result);
  fetchResult.mockResolvedValueOnce(Response.json({ success: true, data: { feedback: [] } }));
  openResult();
  expect((await screen.findByRole("alert")).textContent).toContain("Không thể tải kết quả");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(await screen.findByRole("heading", { name: result.title })).toBeTruthy();
  const resultCalls = fetchResult.mock.calls.filter(([url]) => String(url).endsWith("/result"));
  expect(resultCalls).toHaveLength(2);
});

it("renders regradedAt badge in header and submits question feedback to show status badge", async () => {
  let resolvePost!: (res: Response) => void;
  fetchResult.mockImplementation((url: unknown, init?: RequestInit) => {
    const target = String(url);
    if (target.endsWith("/result")) {
      return Promise.resolve(
        Response.json({
          success: true,
          data: { ...result, regradedAt: "2026-12-13T04:15:00Z" },
        }),
      );
    }
    if (target.endsWith("/question-feedback")) {
      return Promise.resolve(Response.json({ success: true, data: { feedback: [] } }));
    }
    if (target.endsWith("/questions/q1/feedback") && init?.method === "POST") {
      return new Promise<Response>((resolve) => {
        resolvePost = resolve;
      });
    }
    return Promise.reject(new Error(`Unexpected URL ${target}`));
  });

  openResult();
  expect(await screen.findByText(/Điểm đã được cập nhật/)).toBeTruthy();
  expect(screen.getByText(/11:15 13\/12\/2026/)).toBeTruthy();

  fireEvent.click(screen.getByRole("button", { name: "Báo lỗi câu hỏi 1" }));
  const dialog = screen.getByRole("dialog", { name: "Báo lỗi Câu 1" });
  fireEvent.click(within(dialog).getByLabelText("Đáp án có thể sai"));
  fireEvent.change(within(dialog).getByLabelText("Mô tả chi tiết"), {
    target: { value: "Đáp án đúng phải là 1,50." },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Gửi phản hồi" }));

  expect(
    within(dialog).getByRole<HTMLButtonElement>("button", { name: "Đang gửi…" }).disabled,
  ).toBe(true);

  await act(async () =>
    resolvePost(
      Response.json(
        {
          success: true,
          data: {
            feedbackId: "fb-1",
            attemptId: "attempt-a",
            questionId: "q1",
            position: 1,
            category: "WRONG_ANSWER_KEY",
            comment: "Đáp án đúng phải là 1,50.",
            status: "OPEN",
            createdAt: "2026-12-13T04:20:00Z",
            closedAt: null,
            closeNote: null,
            regradeId: null,
          },
        },
        { status: 201 },
      ),
    ),
  );

  expect(await screen.findByText("Đã gửi phản hồi · Đang xem xét")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Báo lỗi câu hỏi 1" })).toBeNull();
});

it("displays existing feedback status badges from server", async () => {
  fetchResult.mockImplementation((url: unknown) => {
    const target = String(url);
    if (target.endsWith("/result")) {
      return Promise.resolve(Response.json({ success: true, data: result }));
    }
    if (target.endsWith("/question-feedback")) {
      return Promise.resolve(
        Response.json({
          success: true,
          data: {
            feedback: [
              {
                feedbackId: "fb-1",
                attemptId: "attempt-a",
                questionId: "q1",
                position: 1,
                category: "WRONG_ANSWER_KEY",
                comment: "Xem lại đáp án.",
                status: "RESOLVED",
                createdAt: "2026-12-13T04:20:00Z",
                closedAt: "2026-12-13T04:30:00Z",
                closeNote: null,
                regradeId: "rg-1",
              },
            ],
          },
        }),
      );
    }
    return Promise.reject(new Error(`Unexpected URL ${target}`));
  });

  openResult();
  expect(await screen.findByText("Đã gửi phản hồi · Đã xử lý")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Báo lỗi câu hỏi 1" })).toBeNull();
});
