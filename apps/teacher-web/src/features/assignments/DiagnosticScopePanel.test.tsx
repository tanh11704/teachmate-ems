// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { AssignmentDiagnosticScope } from "./api";
import { DiagnosticScopePanel } from "./DiagnosticScopePanel";

const mocks = vi.hoisted(() => ({
  diagnosticScope: vi.fn(),
  assignmentApi: vi.fn(),
  workspaceId: "workspace-a",
}));
const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", () => ({ assignmentApi: mocks.assignmentApi }));

const details = { subjectName: "Toán", chapterName: "Hàm số", lessonName: null };
const longConcept = "Đồ thị hàm số và xác định tọa độ giao điểm của các đường biểu diễn";
const coverage: AssignmentDiagnosticScope = {
  assignmentId: "assignment-a",
  assessmentId: "assessment-a",
  publicationId: "publication-a",
  classroomId: "classroom-a",
  recipientCount: 1,
  conceptsConfirmedBy: "teacher",
  conceptsConfirmedAt: "2026-12-10T02:30:00Z",
  questionCount: 8,
  outOfScopeQuestionCount: 1,
  uncoveredConceptIds: ["quadratic"],
  concepts: [
    { conceptId: "linear", name: "Hàm số bậc nhất", questionCount: 4, ...details },
    { conceptId: "graph", name: longConcept, questionCount: 3, ...details },
    { conceptId: "quadratic", name: "Phương trình bậc hai", questionCount: 0, ...details },
  ],
};
const ids = { assessmentId: "assessment-a", assignmentId: "assignment-a" };
const openScope = () =>
  fireEvent.click(screen.getByRole("button", { name: "Xem phạm vi kiểm tra" }));

beforeEach(() => {
  mocks.diagnosticScope.mockReset().mockResolvedValue(coverage);
  mocks.assignmentApi.mockReset().mockReturnValue({ diagnosticScope: mocks.diagnosticScope });
  mocks.workspaceId = "workspace-a";
});
afterEach(cleanup);

describe("supplementary diagnostic scope", () => {
  it("loads only after expansion, shows coverage and keeps labels wrappable", async () => {
    let resolve!: (scope: AssignmentDiagnosticScope) => void;
    mocks.diagnosticScope.mockReturnValueOnce(new Promise((done) => (resolve = done)));
    render(<DiagnosticScopePanel {...ids} />);

    const toggle = screen.getByRole("button", { name: "Xem phạm vi kiểm tra" });
    expect(toggle.getAttribute("aria-expanded")).toBe("false");
    expect(toggle.classList.contains("w-full")).toBe(true);
    expect(mocks.diagnosticScope).not.toHaveBeenCalled();
    openScope();
    expect(toggle.getAttribute("aria-expanded")).toBe("true");
    const region = screen.getByRole("region", { name: "Phạm vi kiểm tra" });
    expect(toggle.getAttribute("aria-controls")).toBe(region.id);
    expect(within(region).getByRole("status").textContent).toBe("Đang tải phạm vi…");
    await act(async () => resolve(coverage));

    expect(within(region).getByText("Phạm vi đã xác nhận · 3 concept · 8 câu")).toBeTruthy();
    expect(region.querySelector("time")?.dateTime).toBe(coverage.conceptsConfirmedAt);
    expect(region.querySelector("time")?.textContent).toContain("09:30");
    const list = within(region).getByRole("list", { name: "Concept đã xác nhận" });
    const [linear, graph, quadratic] = within(list).getAllByRole("listitem");
    expect(linear?.textContent).toBe("Hàm số bậc nhất· 4 câu");
    expect(graph?.textContent).toBe(`${longConcept}· 3 câu`);
    expect(within(quadratic!).getByText("Chưa có câu hỏi")).toBeTruthy();
    expect(quadratic?.textContent).toContain("Phương trình bậc hai");
    expect(list.classList.contains("flex-wrap")).toBe(true);
    expect(within(list).getByText(longConcept).classList.contains("break-words")).toBe(true);
    expect(within(region).getByText("1 câu ngoài phạm vi")).toBeTruthy();
    expect(region.textContent).toContain("Kết quả theo phạm vi sẽ hiển thị khi học sinh nộp bài");
    expect(region.textContent).toContain("Chưa có kết quả không có nghĩa là học sinh học yếu.");

    fireEvent.click(toggle);
    expect(screen.queryByRole("region")).toBeNull();
  });

  it("lets teachers retry a failed scope read", async () => {
    mocks.diagnosticScope.mockRejectedValueOnce(new Error("Không tải được phạm vi."));
    render(<DiagnosticScopePanel {...ids} />);
    openScope();
    expect((await screen.findByRole("alert")).textContent).toBe("Không tải được phạm vi.");
    fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
    expect(await screen.findByText("Phạm vi đã xác nhận · 3 concept · 8 câu")).toBeTruthy();
    expect(mocks.diagnosticScope).toHaveBeenCalledTimes(2);
  });

  it("shows a missing-scope message on 404", async () => {
    mocks.diagnosticScope.mockRejectedValueOnce(
      new ApiError(404, { code: "ASSIGNMENT_NOT_FOUND" }),
    );
    render(<DiagnosticScopePanel {...ids} initiallyExpanded />);
    expect((await screen.findByRole("alert")).textContent).toBe(
      "Không tìm thấy phạm vi kiểm tra của lần giao bài này.",
    );
  });

  it("shows a permission-denied message without scope content on 403", async () => {
    mocks.diagnosticScope.mockRejectedValueOnce(new ApiError(403, { code: "ACCESS_DENIED" }));
    render(<DiagnosticScopePanel {...ids} />);
    openScope();
    expect((await screen.findByRole("alert")).textContent).toBe(
      "Bạn không có quyền xem phạm vi kiểm tra.",
    );
    expect(screen.queryByRole("list")).toBeNull();
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
  });

  it("keeps unavailable labels anonymous and hides the note when every question is in scope", async () => {
    mocks.diagnosticScope.mockResolvedValueOnce({
      ...coverage,
      outOfScopeQuestionCount: 0,
      concepts: [{ conceptId: "hidden-id", name: null, questionCount: 4, ...details }],
      uncoveredConceptIds: [],
    });
    render(<DiagnosticScopePanel {...ids} initiallyExpanded />);
    expect(await screen.findByText("Concept không còn hiển thị")).toBeTruthy();
    expect(screen.queryByText("hidden-id")).toBeNull();
    expect(screen.queryByText(/câu ngoài phạm vi/)).toBeNull();
  });

  it("aborts and ignores a pending read when the workspace changes", async () => {
    let resolve!: (scope: AssignmentDiagnosticScope) => void;
    mocks.diagnosticScope.mockReturnValueOnce(new Promise((done) => (resolve = done)));
    const view = render(<DiagnosticScopePanel {...ids} initiallyExpanded />);
    const oldSignal = mocks.diagnosticScope.mock.calls[0]?.[2] as AbortSignal;
    mocks.workspaceId = "workspace-b";
    mocks.diagnosticScope.mockRejectedValueOnce(new ApiError(403, { code: "ACCESS_DENIED" }));
    view.rerender(<DiagnosticScopePanel {...ids} initiallyExpanded />);
    expect(oldSignal.aborted).toBe(true);
    expect(mocks.assignmentApi.mock.lastCall?.[2]).toBe("workspace-b");
    await act(async () => resolve(coverage));
    expect((await screen.findByRole("alert")).textContent).toBe(
      "Bạn không có quyền xem phạm vi kiểm tra.",
    );
    expect(screen.queryByText("Hàm số bậc nhất")).toBeNull();
  });
});
