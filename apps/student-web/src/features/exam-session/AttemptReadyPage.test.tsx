// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AttemptReadyPage } from "./AttemptReadyPage";
import type { StudentAttempt } from "./api";

const mocks = vi.hoisted(() => ({ useAuthSession: vi.fn() }));
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: mocks.useAuthSession }));

const attempt: StudentAttempt = {
  attemptId: "07b1afeb-bef3-46e0-ab1d-d8ca9a789d05",
  assignmentId: "378634e7-92de-4617-a4b8-8a6beecf2886",
  attemptNumber: 1,
  maxAttempts: 2,
  assessmentType: "HOMEWORK",
  durationSeconds: 1800,
  status: "IN_PROGRESS",
  startedAt: "2026-12-04T09:30:00Z",
  deadline: "2026-12-04T10:00:00Z",
  serverTime: "2026-12-04T09:35:00Z",
  title: "Ôn tập phân số",
  items: [
    {
      position: 1,
      questionId: "q3",
      type: "TRUE_FALSE",
      content: "Nội dung câu đúng sai",
      options: [],
      expectedTimeSeconds: 120,
    },
    {
      position: 2,
      questionId: "q1",
      type: "MULTIPLE_CHOICE",
      content: "Nội dung trắc nghiệm",
      options: [{ itemKey: "A", content: "Nội dung phương án A" }],
      expectedTimeSeconds: 60,
    },
    {
      position: 3,
      questionId: "q2",
      type: "ESSAY",
      content: "Nội dung tự luận",
      options: [],
      expectedTimeSeconds: 300,
    },
  ],
};
const session: LoginSession = {
  accessToken: "test-access",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "student",
    email: "test@example.invalid",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "other",
        workspaceName: "Reviewer",
        workspaceType: "ORGANIZATION",
        roles: ["REVIEWER"],
        permissions: ["ASSESSMENT_TAKE"],
      },
      {
        workspaceId: "take-only",
        workspaceName: "Lớp học khác",
        workspaceType: "ORGANIZATION",
        roles: ["STUDENT"],
        permissions: ["ASSESSMENT_TAKE"],
      },
      {
        workspaceId: "personal",
        workspaceName: "Học sinh",
        workspaceType: "PERSONAL",
        roles: ["STUDENT"],
        permissions: ["ASSESSMENT_READ", "ASSESSMENT_TAKE"],
      },
    ],
  },
};

function renderPage() {
  return render(
    <MemoryRouter initialEntries={[`/attempts/${attempt.attemptId}`]}>
      <Routes>
        <Route path="/attempts/:attemptId" element={<AttemptReadyPage />} />
        <Route path="/assessments" element={<h1>Danh sách bài</h1>} />
      </Routes>
    </MemoryRouter>,
  );
}

function response(status: number, data: StudentAttempt = attempt) {
  return new Response(JSON.stringify(status === 200 ? { success: true, data } : {}), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

beforeEach(() => {
  mocks.useAuthSession.mockReset().mockReturnValue({ session });
  vi.stubEnv("VITE_API_BASE_URL", "http://api.example.test");
});
afterEach(() => {
  cleanup();
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

it("loads a bookmarked attempt with the tenant preferred by the assignment list and shows stored question positions", async () => {
  let finish!: (result: Response) => void;
  const fetch = vi.fn().mockReturnValue(new Promise<Response>((resolve) => (finish = resolve)));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  expect(screen.getByRole("status").textContent).toContain("Đang tải bài làm");
  await act(async () => finish(response(200)));
  expect(screen.getByRole("heading", { name: attempt.title })).toBeTruthy();
  expect(screen.getByText(/17:00/).tagName).toBe("TIME");
  expect(screen.getByText(/16:30/).tagName).toBe("TIME");
  expect(screen.getByText("Đang làm")).toBeTruthy();
  expect(screen.getByText("1/2")).toBeTruthy();
  const navigator = screen.getByRole("region", { name: "Danh sách câu hỏi" });
  expect(
    within(navigator)
      .getAllByRole("listitem")
      .map((item) => item.textContent),
  ).toEqual(["1Đúng–Sai", "2Trắc nghiệm", "3Tự luận"]);
  expect(screen.queryByText(/Nội dung (câu đúng sai|trắc nghiệm|tự luận|phương án A)/)).toBeNull();
  expect(fetch).toHaveBeenCalledExactlyOnceWith(
    `http://api.example.test/api/v1/attempts/${attempt.attemptId}`,
    {
      headers: { Authorization: "Bearer test-access", "X-Tenant-Id": "personal" },
      signal: expect.any(AbortSignal),
    },
  );
  fireEvent.click(screen.getByRole("link", { name: "Quay lại danh sách bài" }));
  expect(screen.getByRole("heading", { name: "Danh sách bài" })).toBeTruthy();
});

it.each([
  ["IN_PROGRESS", attempt.deadline],
  ["EXPIRED", attempt.serverTime],
] as const)("shows expiry for %s at server time %s", async (status, serverTime) => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(response(200, { ...attempt, status, serverTime })),
  );
  renderPage();
  expect(await screen.findByText("Đã hết giờ")).toBeTruthy();
  expect(screen.queryByText("Đang làm")).toBeNull();
});

it.each([
  [404, "Không tìm thấy bài làm."],
  [403, "Bạn không có quyền làm bài này."],
] as const)("conceals or denies unavailable attempts for %s", async (status, message) => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue(response(status)));
  renderPage();
  expect((await screen.findByRole("alert")).textContent).toBe(message);
  expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
});

it("retries a transient GET failure", async () => {
  const fetch = vi.fn().mockResolvedValueOnce(response(500)).mockResolvedValueOnce(response(200));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  expect((await screen.findByRole("alert")).textContent).toContain("Không thể tải bài làm");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(await screen.findByRole("heading", { name: attempt.title })).toBeTruthy();
  expect(fetch).toHaveBeenCalledTimes(2);
});

it("blocks a direct visit without ASSESSMENT_TAKE in a student membership", () => {
  const fetch = vi.fn();
  vi.stubGlobal("fetch", fetch);
  mocks.useAuthSession.mockReturnValue({
    session: { ...session, user: { ...session.user, memberships: [session.user.memberships[0]] } },
  });
  renderPage();
  expect(screen.getByRole("alert").textContent).toBe("Bạn không có quyền làm bài này.");
  expect(fetch).not.toHaveBeenCalled();
});
