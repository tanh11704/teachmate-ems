// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AttemptReadyPage } from "./AttemptReadyPage";
import type { AttemptAnswerReceipt, StudentAttempt, StudentAttemptAnswer } from "./api";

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
      options: [{ itemKey: "A", content: "Nội dung mệnh đề A" }],
      expectedTimeSeconds: 120,
    },
    {
      position: 2,
      questionId: "q1",
      type: "MULTIPLE_CHOICE",
      content: "Nội dung trắc nghiệm",
      options: [
        { itemKey: "A", content: "Nội dung phương án A" },
        { itemKey: "B", content: "Nội dung phương án B" },
        { itemKey: "C", content: "Nội dung phương án C" },
      ],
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

function page() {
  return (
    <MemoryRouter initialEntries={[`/attempts/${attempt.attemptId}`]}>
      <Routes>
        <Route path="/attempts/:attemptId" element={<AttemptReadyPage />} />
        <Route path="/assessments" element={<h1>Danh sách bài</h1>} />
      </Routes>
    </MemoryRouter>
  );
}

function renderPage() {
  return render(page());
}

function response(
  status: number,
  data: StudentAttempt | StudentAttemptAnswer | AttemptAnswerReceipt = attempt,
) {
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
  expect(screen.getByText("Đang làm", { selector: "header span" })).toBeTruthy();
  expect(screen.getByText("1/2")).toBeTruthy();
  const navigator = screen.getByRole("navigation", { name: "Điều hướng câu hỏi" });
  expect(
    within(navigator)
      .getAllByRole("listitem")
      .map((item) => item.textContent),
  ).toEqual(["1", "2", "3"]);
  expect(screen.getByText("Nội dung câu đúng sai")).toBeTruthy();
  expect(screen.queryByText(/Nội dung (trắc nghiệm|tự luận|phương án A)/)).toBeNull();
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

it("sends authenticated PUT, PUT and DELETE for selecting, changing and clearing an answer", async () => {
  const saved = { questionId: "q1", updatedAt: attempt.serverTime };
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200))
    .mockResolvedValueOnce(response(200, { ...saved, selectedKey: "B", version: 1 }))
    .mockResolvedValueOnce(response(200, { ...saved, selectedKey: "C", version: 2 }))
    .mockResolvedValueOnce(response(200, { ...saved, version: 3 }));
  vi.stubGlobal("fetch", fetch);
  renderPage();

  fireEvent.click(await screen.findByRole("button", { name: "Câu 2, chưa trả lời" }));
  fireEvent.click(screen.getByRole("radio", { name: /phương án B/ }));
  await screen.findByText("Đã lưu lúc 16:35");
  fireEvent.click(screen.getByRole("radio", { name: /phương án C/ }));
  await screen.findByText("Đã lưu lúc 16:35");
  fireEvent.click(screen.getByRole("button", { name: "Xóa câu trả lời" }));
  await screen.findByText("Đã lưu lúc 16:35");

  const url = `http://api.example.test/api/v1/attempts/${attempt.attemptId}/answers/q1`;
  const headers = { Authorization: "Bearer test-access", "X-Tenant-Id": "personal" };
  expect(fetch.mock.calls.slice(1)).toEqual([
    [
      url,
      {
        method: "PUT",
        headers: { ...headers, "Content-Type": "application/json" },
        body: '{"selectedKey":"B"}',
      },
    ],
    [
      url,
      {
        method: "PUT",
        headers: { ...headers, "Content-Type": "application/json" },
        body: '{"selectedKey":"C"}',
      },
    ],
    [url, { method: "DELETE", headers }],
  ]);
  expect(screen.queryByRole("radio", { checked: true })).toBeNull();
});

it("keeps the workspace mounted after a token refresh and uses the new credentials on save", async () => {
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200))
    .mockResolvedValueOnce(
      response(200, {
        questionId: "q1",
        selectedKey: "B",
        version: 1,
        updatedAt: attempt.serverTime,
      }),
    );
  vi.stubGlobal("fetch", fetch);
  const view = renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Câu 2, chưa trả lời" }));

  mocks.useAuthSession.mockReturnValue({ session: { ...session, accessToken: "new-access" } });
  view.rerender(page());
  fireEvent.click(screen.getByRole("radio", { name: /phương án B/ }));
  await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2));
  expect(fetch.mock.calls[1]?.[1]?.headers).toMatchObject({ Authorization: "Bearer new-access" });
  expect(await screen.findByText("Đã lưu lúc 16:35")).toBeTruthy();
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
  expect(screen.queryByText("Đang làm", { selector: "header span" })).toBeNull();
  expect(screen.getByRole("alert").textContent).toContain("không còn nhận câu trả lời");
  expect(
    (screen.getByRole("radio", { name: "Đúng" }) as HTMLInputElement).matches(":disabled"),
  ).toBe(true);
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
