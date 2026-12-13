// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AssessmentItemAnalysis } from "./AssessmentItemAnalysis";
import { itemAnalysisPath, type ItemAnalysisReport } from "./itemAnalysis";

const mocks = vi.hoisted(() => ({
  session: null as LoginSession | null,
  workspaceId: "workspace-1",
  get: vi.fn(),
}));

vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", () => ({ assessmentApi: () => ({ itemAnalysis: mocks.get }) }));
vi.mock("../questions/QuestionContent", () => ({
  QuestionContent: ({ value }: { value: string }) => <p>{value}</p>,
}));

const baseReport = {
  assessmentId: "assessment-1",
  publicationId: "publication-1",
  revisionNumber: 2,
  title: "Kiểm tra Đại số",
};
const disconnected: ItemAnalysisReport = {
  ...baseReport,
  dataSourceStatus: "NOT_CONNECTED",
  statistics: null,
  blueprintCoverage: null,
};
const connected: ItemAnalysisReport = {
  ...baseReport,
  dataSourceStatus: "CONNECTED",
  blueprintCoverage: {
    blueprintVersion: 1,
    cells: [
      {
        position: 1,
        conceptLabel: "Phương trình bậc nhất",
        cognitiveLevel: "NHAN_BIET",
        requestedCount: 1,
        publishedCount: 1,
      },
    ],
  },
  statistics: {
    attemptSampleSize: 40,
    items: [
      {
        question: { questionId: "q1", questionVersion: 3, content: "Giải phương trình 2x + 1 = 5" },
        sampleSize: 7,
        discriminationSampleSize: 6,
        correctRate: null,
        discrimination: null,
        confidence: "INSUFFICIENT_DATA",
        flags: ["SMALL_SAMPLE", "EXTREME_SCORES"],
        distribution: {
          choices: [
            { option: { optionId: "A", content: "x = 2" }, count: 7 },
            { option: { optionId: "B", content: "x = 4" }, count: 0 },
          ],
          statements: [],
          omittedCount: 0,
          unknownCount: 0,
        },
      },
    ],
  },
};

function openReport() {
  return render(
    <MemoryRouter
      initialEntries={[itemAnalysisPath(baseReport.assessmentId, baseReport.publicationId)]}
    >
      <Routes>
        <Route
          path="/assessments/:assessmentId/publications/:publicationId/item-analysis"
          element={<AssessmentItemAnalysis />}
        />
      </Routes>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  mocks.get.mockReset();
  mocks.workspaceId = "workspace-1";
  mocks.session = {
    accessToken: "test-session",
    expiresAt: "2099-12-01T00:00:00Z",
    user: {
      id: "teacher-1",
      email: "teacher@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "workspace-1",
          workspaceName: "Lớp thử nghiệm",
          workspaceType: "PERSONAL",
          roles: ["TEACHER"],
          permissions: ["ASSESSMENT_MANAGE", "LEARNER_ANALYTICS_READ"],
        },
      ],
    },
  };
});

afterEach(cleanup);

describe("Phân tích câu hỏi", () => {
  it("shows loading then explains that the source is unavailable with no fabricated statistics", async () => {
    mocks.get.mockResolvedValue(disconnected);
    openReport();

    expect(screen.getByText("Đang tải báo cáo…")).toBeTruthy();
    expect(await screen.findByText("Chưa có dữ liệu chấm để phân tích")).toBeTruthy();
    expect(screen.getByTestId("item-analysis-back").getAttribute("href")).toBe(
      "/assessments?assessmentId=assessment-1",
    );
    expect(screen.queryByText("Cỡ mẫu")).toBeNull();
    expect(screen.queryByText("Độ phủ ma trận")).toBeNull();
    expect(mocks.get).toHaveBeenCalledWith("assessment-1", "publication-1");
  });

  it("displays coverage, insufficient data and the exact question revision with the distribution", async () => {
    mocks.get.mockResolvedValue(connected);
    openReport();

    expect(await screen.findByText("Phương trình bậc nhất")).toBeTruthy();
    expect(screen.getByText("Chưa đủ mẫu")).toBeTruthy();
    expect(screen.getByText("Cỡ mẫu nhỏ")).toBeTruthy();
    expect(screen.getByText(/Kết quả cực đoan/)).toBeTruthy();
    expect(screen.getByText("Chưa xác định")).toBeTruthy();
    const detail = screen.getByText("Chi tiết câu 1 · Phiên bản 3");
    expect(detail.closest("details")?.open).toBe(true);
    fireEvent.click(detail);
    await waitFor(() => expect(screen.queryByText("Phân bố lựa chọn")).toBeNull());
    fireEvent.click(detail);
    expect(await screen.findByText("Giải phương trình 2x + 1 = 5")).toBeTruthy();
    expect(screen.getByText("Phân bố lựa chọn")).toBeTruthy();
    expect(screen.getByText("0 lượt", { exact: true })).toBeTruthy();
  });

  it("handles connected empty reports and separates denied requests from retryable failures", async () => {
    let resolveRetry!: (report: ItemAnalysisReport) => void;
    const retryResponse = new Promise<ItemAnalysisReport>((resolve) => {
      resolveRetry = resolve;
    });
    mocks.get.mockRejectedValueOnce(new ApiError(503, {})).mockReturnValueOnce(retryResponse);
    openReport();

    await screen.findByText("Không thể tải báo cáo.");
    const retry = screen.getByRole("button", { name: "Thử lại" });
    expect(retry.classList.contains("assessment-button-primary")).toBe(true);
    fireEvent.click(retry);
    const pending = screen.getByRole("button", { name: "Đang tải lại báo cáo…" });
    expect(pending).toHaveProperty("disabled", true);
    fireEvent.click(pending);
    expect(mocks.get).toHaveBeenCalledTimes(2);
    resolveRetry({ ...connected, statistics: { attemptSampleSize: 0, items: [] } });
    expect(await screen.findByText("Chưa có lượt làm bài đã chấm hợp lệ.")).toBeTruthy();

    cleanup();
    mocks.get.mockRejectedValueOnce(new ApiError(403, {}));
    openReport();
    expect(
      await screen.findByText("Bạn không có quyền xem báo cáo trong không gian này."),
    ).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
  });

  it("does not request a report after switching workspaces without analytics permission", async () => {
    mocks.get.mockResolvedValue(connected);
    const page = openReport();
    expect(await screen.findByText("Phương trình bậc nhất")).toBeTruthy();
    mocks.workspaceId = "workspace-2";
    page.rerender(
      <MemoryRouter
        initialEntries={[itemAnalysisPath(baseReport.assessmentId, baseReport.publicationId)]}
      >
        <Routes>
          <Route
            path="/assessments/:assessmentId/publications/:publicationId/item-analysis"
            element={<AssessmentItemAnalysis />}
          />
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByText("Bạn không có quyền xem báo cáo trong không gian này."),
    ).toBeTruthy();
    expect(screen.queryByText("Phương trình bậc nhất")).toBeNull();
    await waitFor(() => expect(mocks.get).toHaveBeenCalledTimes(1));
  });
});
