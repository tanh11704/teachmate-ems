// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { StudentTwinPanel } from "./StudentTwinPanel";
import type { StudentTwin, StudentTwinConcept } from "./api";

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const props = {
  session,
  tenantId: "workspace-a",
  classroomId: "class-a",
  classroomName: "Toán 7A",
  enrollmentId: "enrollment-a",
  rosterName: "Minh An",
  onClose: vi.fn(),
};
const empty: StudentTwin = {
  student: { accountId: "student", displayName: "Minh An" },
  classroomId: "class-a",
  enrollmentId: "enrollment-a",
  asOf: null,
  policy: { version: "d13-unconfigured", configured: false },
  concepts: [],
};
const observedAt = "2026-12-13T09:00:00Z";
const blankConcept: StudentTwinConcept = {
  conceptId: "decimals",
  name: "Số thập phân",
  subjectName: "Toán",
  masteryEstimate: null,
  attemptCount: 0,
  validItemCount: 0,
  lastObservedAt: null,
  maturity: "NEW",
  sources: [],
  history: [],
  evidence: [],
};
const fractions: StudentTwinConcept = {
  ...blankConcept,
  conceptId: "fractions",
  name: "Phân số",
  maturity: "INSUFFICIENT_DATA",
  attemptCount: 1,
  validItemCount: 2,
  lastObservedAt: observedAt,
  sources: ["QUIZ"],
  history: [
    {
      asOf: observedAt,
      maturity: "INSUFFICIENT_DATA",
      policyVersion: "d13-unconfigured",
      attemptCount: 1,
    },
  ],
  evidence: [
    {
      attemptId: "attempt",
      assignmentId: "assignment",
      assignmentKind: "STANDARD",
      sourceType: "QUIZ",
      observedAt,
      itemCount: 2,
      answeredCount: 1,
      unansweredCount: 1,
      pendingReviewCount: 0,
      earnedScore: 0.5,
      maxScore: 2,
      quality: "VALID",
      policyVersion: "d13-unconfigured",
    },
  ],
};

beforeEach(() => {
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
});

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const response = (data: StudentTwin) => json({ success: true, data });

it("shows a loading status and aborts the read when the panel is removed", () => {
  const fetchMock = vi.fn(() => new Promise<Response>(() => {}));
  vi.stubGlobal("fetch", fetchMock);
  const panel = render(<StudentTwinPanel {...props} />);
  expect(screen.getByRole("dialog", { name: "Hồ sơ tiến triển" })).toBeTruthy();
  expect(screen.getByRole("status").textContent).toBe("Đang tải hồ sơ…");
  const [, init] = vi.mocked(fetch).mock.calls[0]!;
  panel.unmount();
  expect(init?.signal?.aborted).toBe(true);
});

it.each([
  [403, "Bạn không có quyền xem hồ sơ của học sinh này."],
  [404, "Không tìm thấy học sinh trong lớp này."],
])("displays the expected response for HTTP %i", async (status, message) => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json({}, status)));
  render(<StudentTwinPanel {...props} />);
  expect((await screen.findByRole("alert")).textContent).toBe(message);
});

it("retries a failed read and provides an image fallback for an empty twin", async () => {
  const fetchMock = vi
    .fn()
    .mockResolvedValueOnce(json({}, 503))
    .mockResolvedValueOnce(response(empty));
  vi.stubGlobal("fetch", fetchMock);
  const { container } = render(<StudentTwinPanel {...props} />);
  expect((await screen.findByRole("alert")).textContent).toContain("Không tải được");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(
    await screen.findByText("Học sinh chưa có kết quả bài làm hợp lệ trong lớp này."),
  ).toBeTruthy();
  expect(fetchMock).toHaveBeenCalledTimes(2);
  const image = container.querySelector("img");
  expect(image?.alt).toBe("");
  expect(image?.width).toBe(480);
  expect(image?.height).toBe(307);
  fireEvent.error(image!);
  expect(container.querySelector("img")).toBeNull();
  expect(container.querySelector('[aria-hidden="true"] .text-brand.size-10')).toBeTruthy();
});

it("shows concept-specific maturity, the D13 callout and the evidence timeline", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      response({
        ...empty,
        asOf: observedAt,
        concepts: [fractions, blankConcept],
      }),
    ),
  );
  render(<StudentTwinPanel {...props} />);
  const name = await screen.findByRole("heading", { name: "Phân số" });
  const card = within(name.closest("li")!);
  expect(card.getAllByText("Thiếu bằng chứng")).toHaveLength(2);
  const newCard = within(screen.getByRole("heading", { name: "Số thập phân" }).closest("li")!);
  expect(newCard.getByText("Chưa có bằng chứng")).toBeTruthy();
  expect(newCard.getByText("Chưa được đánh giá — thiếu bằng chứng")).toBeTruthy();
  expect(screen.getByText(/ngưỡng đủ dữ liệu.*D13/i)).toBeTruthy();
  expect(screen.queryByText(/\d+\s*%/)).toBeNull();
  expect(screen.getAllByText(/\byếu\b/)).toHaveLength(1);
  const summary = card.getByText("Bằng chứng (1)").closest("summary")!;
  summary.focus();
  expect(document.activeElement).toBe(summary);
  fireEvent.click(summary);
  expect(summary.parentElement).toHaveProperty("open", true);
  expect(card.getByText("0,5 / 2 điểm")).toBeTruthy();
  expect(card.getByText("1 đã trả lời · 1 bỏ trống")).toBeTruthy();
});

it("renders the localized mastery percentage when the policy permits it, including zero", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      response({
        ...empty,
        policy: { version: "test-policy-not-d13", configured: true },
        concepts: [
          { ...fractions, maturity: "EMERGING", masteryEstimate: 0.625 },
          { ...blankConcept, maturity: "ESTABLISHED", masteryEstimate: 0 },
        ],
      }),
    ),
  );
  render(<StudentTwinPanel {...props} />);
  expect(await screen.findByText(/62,5\s*%/)).toBeTruthy();
  expect(screen.getByText(/^0\s*%$/)).toBeTruthy();
  expect(screen.getByText("Đang hình thành")).toBeTruthy();
  expect(screen.getByText("Đủ bằng chứng")).toBeTruthy();
  expect(screen.queryByText(/ngưỡng đủ dữ liệu.*D13/i)).toBeNull();
});

it("discards responses from the previous workspace when the tenant changes", async () => {
  let finishFirst!: (result: Response) => void;
  const first = new Promise<Response>((resolve) => {
    finishFirst = resolve;
  });
  const fetchMock = vi
    .fn()
    .mockReturnValueOnce(first)
    .mockResolvedValueOnce(
      response({ ...empty, student: { accountId: "peer", displayName: "Học sinh lớp khác" } }),
    );
  vi.stubGlobal("fetch", fetchMock);
  const panel = render(<StudentTwinPanel {...props} />);
  panel.rerender(<StudentTwinPanel {...props} tenantId="workspace-b" rosterName={null} />);
  expect(await screen.findByText("Học sinh lớp khác")).toBeTruthy();
  expect(fetchMock.mock.calls[0]![1].signal.aborted).toBe(true);
  await act(async () => finishFirst(response(empty)));
  expect(screen.queryByText("Minh An")).toBeNull();
});
