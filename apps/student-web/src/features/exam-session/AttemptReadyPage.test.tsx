// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AttemptReadyPage } from "./AttemptReadyPage";
import type {
  AttemptAnswerReceipt,
  AttemptReview,
  AttemptSubmissionReceipt,
  StudentAttempt,
  StudentAttemptAnswer,
} from "./api";
import type { CbtTelemetryEvent } from "./telemetry/events";

const mocks = vi.hoisted(() => ({ useAuthSession: vi.fn(), telemetryEnabled: false }));
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: mocks.useAuthSession }));
vi.mock("./ExamWorkspace", async (importOriginal) => {
  const { ExamWorkspace } = await importOriginal<typeof import("./ExamWorkspace")>();
  return {
    ExamWorkspace: (props: React.ComponentProps<typeof ExamWorkspace>) => (
      <ExamWorkspace {...props} telemetryEnabled={mocks.telemetryEnabled || undefined} />
    ),
  };
});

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
        <Route path="/guardians" element={<h1>Liên kết phụ huynh</h1>} />
      </Routes>
    </MemoryRouter>
  );
}

function renderPage() {
  return render(page());
}

function response(
  status: number,
  data:
    | StudentAttempt
    | StudentAttemptAnswer
    | AttemptAnswerReceipt
    | AttemptReview
    | AttemptSubmissionReceipt = attempt,
) {
  return new Response(JSON.stringify(status === 200 ? { success: true, data } : {}), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

beforeEach(() => {
  mocks.telemetryEnabled = false;
  mocks.useAuthSession.mockReset().mockReturnValue({ session });
  vi.stubEnv("VITE_API_BASE_URL", "http://api.example.test");
});

function setupSubmissionDialog() {
  HTMLDialogElement.prototype.showModal = function () {
    this.setAttribute("open", "");
  };
  HTMLDialogElement.prototype.close = function () {
    this.removeAttribute("open");
  };
}
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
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
  expect(screen.getByRole("timer").textContent).toBe("00:25:00");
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
      cache: "no-store",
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
        body: '{"selectedKey":"B","expectedVersion":0}',
        signal: expect.any(AbortSignal),
      },
    ],
    [
      url,
      {
        method: "PUT",
        headers: { ...headers, "Content-Type": "application/json" },
        body: '{"selectedKey":"C","expectedVersion":1}',
        signal: expect.any(AbortSignal),
      },
    ],
    [`${url}?expectedVersion=2`, { method: "DELETE", headers, signal: expect.any(AbortSignal) }],
  ]);
  expect(screen.queryByRole("radio", { checked: true })).toBeNull();
});

it("loads the canonical answer on reconnect and uses its version for the next edit", async () => {
  const restored: StudentAttempt = {
    ...attempt,
    items: attempt.items.map((item) =>
      item.questionId === "q1"
        ? {
            ...item,
            answerVersion: 3,
            answer: {
              questionId: "q1",
              selectedKey: "C",
              version: 3,
              updatedAt: attempt.serverTime,
            },
          }
        : item,
    ),
  };
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200))
    .mockRejectedValueOnce(new Error("offline"))
    .mockResolvedValueOnce(response(200, restored))
    .mockResolvedValueOnce(
      response(200, {
        questionId: "q1",
        selectedKey: "A",
        version: 4,
        updatedAt: attempt.serverTime,
      }),
    );
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Câu 2, chưa trả lời" }));
  fireEvent.click(screen.getByRole("radio", { name: /phương án B/ }));
  await screen.findByText("Chưa lưu được câu trả lời");
  await act(async () => fireEvent(window, new Event("online")));
  expect(screen.getByRole("radio", { name: /phương án C/, checked: true })).toBeTruthy();
  expect(screen.getByText("Xung đột")).toBeTruthy();
  expect(fetch).toHaveBeenCalledTimes(3);
  fireEvent.click(screen.getByRole("radio", { name: /phương án A/ }));
  await screen.findByText(/Đã lưu lúc/);
  expect(fetch.mock.calls[3][1]?.body).toBe('{"selectedKey":"A","expectedVersion":3}');
});

it("uses the version of a cleared answer after reloading the page", async () => {
  const cleared: StudentAttempt = {
    ...attempt,
    items: attempt.items.map((item) =>
      item.questionId === "q1" ? { ...item, answerVersion: 3, answer: null } : item,
    ),
  };
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200, cleared))
    .mockResolvedValueOnce(
      response(200, {
        questionId: "q1",
        selectedKey: "A",
        version: 4,
        updatedAt: attempt.serverTime,
      }),
    );
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Câu 2, chưa trả lời" }));
  fireEvent.click(screen.getByRole("radio", { name: /phương án A/ }));
  await screen.findByText(/Đã lưu lúc/);
  expect(fetch.mock.calls[1][1]?.body).toBe('{"selectedKey":"A","expectedVersion":3}');
});

it("recovers a write committed before the connection dropped even if its response fails later", async () => {
  let rejectWrite!: (reason: Error) => void;
  const write = new Promise<Response>((_, reject) => {
    rejectWrite = reject;
  });
  const stored: StudentAttempt = {
    ...attempt,
    items: attempt.items.map((item) =>
      item.questionId === "q1"
        ? {
            ...item,
            answerVersion: 1,
            answer: {
              questionId: "q1",
              selectedKey: "B",
              version: 1,
              updatedAt: attempt.serverTime,
            },
          }
        : item,
    ),
  };
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200))
    .mockReturnValueOnce(write)
    .mockResolvedValueOnce(response(200, stored));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Câu 2, chưa trả lời" }));
  fireEvent.click(screen.getByRole("radio", { name: /phương án B/ }));
  expect(screen.getByText("Đang lưu…")).toBeTruthy();
  await act(async () => fireEvent(window, new Event("online")));
  await act(async () => rejectWrite(new Error("response lost")));
  expect(screen.getByRole("radio", { name: /phương án B/, checked: true })).toBeTruthy();
  expect(screen.getByText(/Đã lưu lúc/)).toBeTruthy();
  expect(fetch).toHaveBeenCalledTimes(3);
});

it("keeps the newer server answer when an older save response arrives after reconnect", async () => {
  let finishWrite!: (result: Response) => void;
  const write = new Promise<Response>((resolve) => {
    finishWrite = resolve;
  });
  const stored: StudentAttempt = {
    ...attempt,
    items: attempt.items.map((item) =>
      item.questionId === "q1"
        ? {
            ...item,
            answerVersion: 2,
            answer: {
              questionId: "q1",
              selectedKey: "C",
              version: 2,
              updatedAt: attempt.serverTime,
            },
          }
        : item,
    ),
  };
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200))
    .mockReturnValueOnce(write)
    .mockResolvedValueOnce(response(200, stored));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Câu 2, chưa trả lời" }));
  fireEvent.click(screen.getByRole("radio", { name: /phương án B/ }));
  fireEvent.click(screen.getByRole("radio", { name: /phương án A/ }));

  await act(async () => fireEvent(window, new Event("online")));
  await act(async () =>
    finishWrite(
      response(200, {
        questionId: "q1",
        selectedKey: "B",
        version: 1,
        updatedAt: attempt.serverTime,
      }),
    ),
  );

  expect(screen.getByRole("radio", { name: /phương án C/, checked: true })).toBeTruthy();
  expect(screen.getByText("Xung đột")).toBeTruthy();
  expect(screen.queryByText(/Đã lưu lúc/)).toBeNull();
  expect(fetch).toHaveBeenCalledTimes(3);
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
  expect(screen.getByRole("timer").textContent).toBe("00:00:00");
});

it("counts down to the deadline while the device clock moves backward and forward", async () => {
  vi.useFakeTimers({ toFake: ["Date", "performance", "setTimeout", "clearTimeout"] });
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValue(response(200, { ...attempt, serverTime: "2026-12-04T09:59:57.500Z" })),
  );
  await act(async () => {
    renderPage();
  });

  const timer = screen.getByRole("timer");
  expect(timer.textContent).toBe("00:00:03");
  vi.setSystemTime(new Date("2000-01-01T00:00:00Z"));
  act(() => vi.advanceTimersByTime(500));
  expect(timer.textContent).toBe("00:00:02");
  vi.setSystemTime(new Date("2100-01-01T00:00:00Z"));
  act(() => vi.advanceTimersByTime(1999));
  expect(timer.textContent).toBe("00:00:01");
  act(() => vi.advanceTimersByTime(1));
  expect(timer.textContent).toBe("00:00:00");
  expect(screen.getByText("Đã hết giờ").getAttribute("role")).toBe("status");
  expect(screen.getByRole("radio", { name: "Đúng" }).matches(":disabled")).toBe(true);
});

it("uses the fresh server time when the attempt page is reopened", async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(response(200))
    .mockResolvedValueOnce(response(200, { ...attempt, serverTime: "2026-12-04T09:50:00Z" }));
  vi.stubGlobal("fetch", fetch);

  const page = renderPage();
  expect((await screen.findByRole("timer")).textContent).toBe("00:25:00");
  page.unmount();
  renderPage();
  expect((await screen.findByRole("timer")).textContent).toBe("00:10:00");
  expect(fetch).toHaveBeenCalledTimes(2);
});

it("reanchors after device sleep without replacing the current draft or dropping focus", async () => {
  vi.spyOn(performance, "now").mockReturnValue(10_000);
  const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
  const withShortAnswer: StudentAttempt = {
    ...attempt,
    items: [
      ...attempt.items.slice(0, 2),
      { ...attempt.items[2], type: "SHORT_ANSWER", shortAnswerMaxLength: 4 },
    ],
  };
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200, withShortAnswer))
    .mockResolvedValueOnce(
      response(200, { ...withShortAnswer, serverTime: "2026-12-04T09:43:00Z" }),
    )
    .mockRejectedValueOnce(new Error("offline"));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  expect((await screen.findByRole("timer")).textContent).toBe("00:25:00");
  fireEvent.click(screen.getByRole("button", { name: "Câu 3, chưa trả lời" }));
  const draft = screen.getByRole<HTMLInputElement>("textbox", { name: "Câu trả lời của bạn" });
  draft.focus();
  fireEvent.change(draft, { target: { value: "1,5" } });
  fireEvent(document, new Event("visibilitychange"));
  expect(fetch).toHaveBeenCalledTimes(1);
  visibility.mockReturnValue("visible");
  await act(async () => fireEvent(document, new Event("visibilitychange")));
  await waitFor(() => expect(screen.getByRole("timer").textContent).toBe("00:17:00"));
  expect(draft.value).toBe("1,5");
  expect(document.activeElement).toBe(draft);
  await act(async () => fireEvent(window, new Event("online")));
  expect(fetch).toHaveBeenCalledTimes(3);
  expect(screen.getByRole("timer").textContent).toBe("00:17:00");
  expect(screen.queryByRole("alert")).toBeNull();
});

it("announces expiry above an open review when the page is restored", async () => {
  vi.spyOn(performance, "now").mockReturnValue(10_000);
  vi.spyOn(document, "visibilityState", "get").mockReturnValue("visible");
  const opened = { ...attempt, review: { open: true, flaggedQuestionIds: ["q3"] } };
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(response(200, opened))
    .mockResolvedValueOnce(
      response(200, { ...attempt, status: "EXPIRED", serverTime: attempt.deadline }),
    );
  vi.stubGlobal("fetch", fetch);
  renderPage();
  const review = await screen.findByRole("region", { name: "Xem lại bài làm" });
  expect(screen.queryByRole("alert")).toBeNull();
  await act(async () => fireEvent(window, new Event("pageshow")));
  const alert = await screen.findByRole("alert");
  expect(alert.textContent).toContain("Bài làm đã hết giờ");
  expect(review.previousElementSibling).toBe(alert);
  expect(screen.getByRole("timer").textContent).toBe("00:00:00");
  expect(within(review).getByRole("button", { name: /Câu 1.*đã đánh dấu/ })).toBeTruthy();
});

it("persists flags and review, restores them after reload and focuses the selected question", async () => {
  const marked = { open: false, flaggedQuestionIds: ["q3"] };
  const opened = { ...marked, open: true };
  const persisted: StudentAttempt = {
    ...attempt,
    items: [
      {
        ...attempt.items[0],
        answer: {
          questionId: "q3",
          statements: { A: false },
          version: 1,
          updatedAt: attempt.serverTime,
        },
      },
      ...attempt.items.slice(1),
    ],
    review: opened,
  };
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(response(200))
    .mockResolvedValueOnce(response(200, marked))
    .mockResolvedValueOnce(response(200, opened))
    .mockResolvedValueOnce(response(200, persisted))
    .mockResolvedValueOnce(response(200, marked))
    .mockResolvedValueOnce(response(200, { ...marked, flaggedQuestionIds: [] }));
  vi.stubGlobal("fetch", fetch);
  const first = renderPage();
  const flag = await screen.findByRole("button", { name: "Đánh dấu câu", pressed: false });
  fireEvent.click(flag);
  await screen.findByRole("button", { name: "Câu 1, chưa trả lời, đã đánh dấu" });
  expect(flag.getAttribute("aria-pressed")).toBe("true");
  fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  expect(await screen.findByRole("heading", { name: "Xem lại bài làm" })).toBe(
    document.activeElement,
  );
  first.unmount();

  renderPage();
  const review = await screen.findByRole("region", { name: "Xem lại bài làm" });
  expect(within(review).getByText(/1\/2 câu đã trả lời/)).toBeTruthy();
  fireEvent.click(within(review).getByRole("button", { name: "Câu 1 đã trả lời đã đánh dấu" }));
  expect(await screen.findByRole("heading", { name: "Câu 1 trên 3" })).toBe(document.activeElement);
  fireEvent.click(screen.getByRole("button", { name: "Đánh dấu câu", pressed: true }));
  await screen.findByRole("button", { name: "Câu 1, đã trả lời" });
  expect(
    fetch.mock.calls.map(([url, init]) => [
      String(url).split(attempt.attemptId)[1],
      init?.method,
      init?.body,
    ]),
  ).toEqual([
    ["", undefined, undefined],
    ["/question-flags/q3", "PUT", '{"enabled":true}'],
    ["/reviews/current", "PUT", '{"enabled":true}'],
    ["", undefined, undefined],
    ["/reviews/current", "PUT", '{"enabled":false}'],
    ["/question-flags/q3", "PUT", '{"enabled":false}'],
  ]);
});

it("shows a failed flag write without marking the question and allows a retry", async () => {
  let finish!: (response: Response) => void;
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(response(200))
    .mockImplementationOnce(
      () =>
        new Promise<Response>((resolve) => {
          finish = resolve;
        }),
    )
    .mockResolvedValueOnce(response(200, { open: false, flaggedQuestionIds: ["q3"] }));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  const flag = await screen.findByRole("button", { name: "Đánh dấu câu" });
  flag.focus();
  fireEvent.click(flag);
  expect(flag.matches(":disabled")).toBe(false);
  expect(flag.getAttribute("aria-disabled")).toBe("true");
  expect(within(flag).getByText("Đang lưu trạng thái…")).toBeTruthy();
  fireEvent.click(flag);
  expect(fetch).toHaveBeenCalledTimes(2);
  await act(async () => finish(response(500)));
  const error = await screen.findByRole("alert");
  expect(flag.nextElementSibling).toBe(error);
  expect(flag.getAttribute("aria-pressed")).toBe("false");
  expect(document.activeElement).toBe(flag);
  fireEvent.click(flag);
  expect(await screen.findByRole("button", { name: "Đánh dấu câu", pressed: true })).toBe(flag);
  expect(document.activeElement).toBe(flag);
});

it("opens review immediately and lets the student retry a failed open inside the panel", async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(response(200))
    .mockResolvedValueOnce(response(500))
    .mockResolvedValueOnce(response(200, { open: true, flaggedQuestionIds: [] }));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Xem lại bài làm" }));
  const review = screen.getByRole("region", { name: "Xem lại bài làm" });
  expect((await within(review).findByRole("alert")).textContent).toContain(
    "Chưa lưu được chế độ xem lại",
  );
  fireEvent.click(within(review).getByRole("button", { name: "Thử lại lưu chế độ xem lại" }));
  await waitFor(() => expect(within(review).queryByRole("status")).toBeNull());
  expect(fetch.mock.calls.slice(1).map(([, init]) => init.body)).toEqual([
    '{"enabled":true}',
    '{"enabled":true}',
  ]);
});

it("keeps the selected question available when closing review fails and retries without reopening", async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(
      response(200, { ...attempt, review: { open: true, flaggedQuestionIds: [] } }),
    )
    .mockResolvedValueOnce(response(500))
    .mockResolvedValueOnce(response(200, { open: false, flaggedQuestionIds: [] }));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Câu 2 chưa trả lời" }));
  const question = screen.getByRole("article");
  expect(screen.getByRole("heading", { name: "Câu 2 trên 3" })).toBe(document.activeElement);
  expect(
    within(question)
      .getByRole("radio", { name: /phương án B/ })
      .matches(":disabled"),
  ).toBe(false);
  expect((await within(question).findByRole("alert")).textContent).toContain(
    "Chưa lưu được chế độ xem lại",
  );
  fireEvent.click(within(question).getByRole("button", { name: "Thử lại lưu chế độ xem lại" }));
  await waitFor(() => expect(screen.queryByText("Đang lưu trạng thái…")).toBeNull());
  expect(screen.queryByRole("region", { name: "Xem lại bài làm" })).toBeNull();
  expect(fetch.mock.calls.slice(1).map(([, init]) => init.body)).toEqual([
    '{"enabled":false}',
    '{"enabled":false}',
  ]);
});

it("allows answering, flagging and reopening while close hangs, then sends the latest mode after timeout", async () => {
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(
      response(200, { ...attempt, review: { open: true, flaggedQuestionIds: [] } }),
    )
    .mockReturnValueOnce(new Promise<Response>(() => {}))
    .mockResolvedValueOnce(
      response(200, {
        questionId: "q1",
        selectedKey: "B",
        version: 1,
        updatedAt: attempt.serverTime,
      }),
    )
    .mockResolvedValueOnce(response(200, { open: false, flaggedQuestionIds: ["q1"] }))
    .mockResolvedValueOnce(response(200, { open: true, flaggedQuestionIds: [] }));
  vi.stubGlobal("fetch", fetch);
  await act(async () => {
    renderPage();
  });
  fireEvent.click(screen.getByRole("button", { name: "Câu 2 chưa trả lời" }));
  const closeSignal = fetch.mock.calls[1][1].signal as AbortSignal;
  await act(async () => {
    fireEvent.click(screen.getByRole("radio", { name: /phương án B/ }));
    fireEvent.click(screen.getByRole("button", { name: "Đánh dấu câu" }));
    fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  });
  const review = screen.getByRole("region", { name: "Xem lại bài làm" });
  expect(within(review).getByRole("button", { name: "Câu 2 đã trả lời đã đánh dấu" })).toBeTruthy();
  expect(fetch).toHaveBeenCalledTimes(4);
  await act(async () => vi.advanceTimersByTimeAsync(9_999));
  expect(closeSignal.aborted).toBe(false);
  await act(async () => vi.advanceTimersByTimeAsync(1));
  expect(closeSignal.aborted).toBe(true);
  expect(fetch.mock.calls[4][1].body).toBe('{"enabled":true}');
  expect(within(review).getByRole("button", { name: "Câu 2 đã trả lời đã đánh dấu" })).toBeTruthy();
  expect(within(review).queryByRole("status")).toBeNull();
});

it("keeps local mode and flags when older review and flag responses arrive late", async () => {
  let finishOpen!: (value: Response) => void;
  let finishClose!: (value: Response) => void;
  let finishFlag!: (value: Response) => void;
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(response(200))
    .mockImplementationOnce(
      () =>
        new Promise<Response>((resolve) => {
          finishFlag = resolve;
        }),
    )
    .mockImplementationOnce(
      () =>
        new Promise<Response>((resolve) => {
          finishOpen = resolve;
        }),
    )
    .mockImplementationOnce(
      () =>
        new Promise<Response>((resolve) => {
          finishClose = resolve;
        }),
    );
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Đánh dấu câu" }));
  fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  fireEvent.click(screen.getByRole("button", { name: "Quay lại câu đang xem" }));
  expect(screen.getByRole("article")).toBeTruthy();
  expect(fetch).toHaveBeenCalledTimes(3);
  await act(async () => finishFlag(response(200, { open: true, flaggedQuestionIds: ["q3"] })));
  expect(screen.getByRole("button", { name: "Đánh dấu câu", pressed: true })).toBeTruthy();
  await act(async () => finishOpen(response(200, { open: true, flaggedQuestionIds: [] })));
  expect(fetch.mock.calls[3][1].body).toBe('{"enabled":false}');
  await act(async () => finishClose(response(200, { open: false, flaggedQuestionIds: [] })));
  expect(screen.getByRole("button", { name: "Đánh dấu câu", pressed: true })).toBeTruthy();
  expect(screen.queryByRole("region", { name: "Xem lại bài làm" })).toBeNull();
});

it("ends a hung flag write after ten seconds without blocking review navigation", async () => {
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(response(200))
    .mockReturnValueOnce(new Promise<Response>(() => {}))
    .mockResolvedValueOnce(response(200, { open: true, flaggedQuestionIds: [] }))
    .mockResolvedValueOnce(response(200, { open: false, flaggedQuestionIds: [] }));
  vi.stubGlobal("fetch", fetch);
  await act(async () => {
    renderPage();
  });
  const flag = screen.getByRole("button", { name: "Đánh dấu câu" });
  fireEvent.click(flag);
  const flagSignal = fetch.mock.calls[1][1].signal as AbortSignal;
  fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  fireEvent.click(screen.getByRole("button", { name: "Quay lại câu đang xem" }));
  await act(async () => vi.advanceTimersByTimeAsync(10_000));
  expect(flagSignal.aborted).toBe(true);
  expect(screen.getByRole("alert").textContent).toContain("Quá thời gian lưu");
  expect(
    screen.getByRole("button", { name: "Đánh dấu câu" }).getAttribute("aria-disabled"),
  ).toBeNull();
});

it("opens and closes review locally after expiry without a PUT", async () => {
  const fetch = vi.fn().mockResolvedValue(response(200, { ...attempt, status: "EXPIRED" }));
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Xem lại bài làm" }));
  fireEvent.click(screen.getByRole("button", { name: "Câu 2 chưa trả lời" }));
  expect(screen.getByRole("heading", { name: "Câu 2 trên 3" })).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  expect(screen.getByRole("region", { name: "Xem lại bài làm" })).toBeTruthy();
  expect(fetch).toHaveBeenCalledTimes(1);
});

it("locks answers when a background review write is rejected at the deadline", async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(
      response(200, { ...attempt, review: { open: true, flaggedQuestionIds: [] } }),
    )
    .mockResolvedValueOnce(
      new Response(JSON.stringify({ code: "ATTEMPT_NOT_IN_PROGRESS" }), {
        status: 409,
        headers: { "Content-Type": "application/problem+json" },
      }),
    );
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Câu 2 chưa trả lời" }));
  await screen.findByText("Đã khóa", { exact: true });
  expect(screen.getByRole("radio", { name: /phương án B/ }).matches(":disabled")).toBe(true);
  expect(screen.queryByRole("button", { name: "Thử lại lưu chế độ xem lại" })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  expect(screen.getByRole("region", { name: "Xem lại bài làm" })).toBeTruthy();
  expect(fetch).toHaveBeenCalledTimes(2);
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

it("shows the guardian consent required state with link to /guardians on 403 GUARDIAN_CONSENT_REQUIRED", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      new Response(
        JSON.stringify({
          code: "GUARDIAN_CONSENT_REQUIRED",
          detail:
            "Bài làm đã lưu được giữ nguyên. Cần người giám hộ xác nhận để tiếp tục; liên hệ giáo viên nếu cần hỗ trợ.",
        }),
        { status: 403, headers: { "Content-Type": "application/problem+json" } },
      ),
    ),
  );
  renderPage();
  await screen.findByRole("heading", { name: "Cần người giám hộ xác nhận" });
  expect(screen.getByRole("alert").textContent).toContain("Bài làm đã lưu được giữ nguyên");
  expect(screen.getByRole("link", { name: "Đi tới Liên kết phụ huynh" }).getAttribute("href")).toBe(
    "/guardians",
  );
});

it("retries an unconfirmed submission with identical data even after the countdown ends", async () => {
  setupSubmissionDialog();
  let rejectSubmit!: (error: unknown) => void;
  const submittedAt = attempt.deadline;
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValueOnce(
      response(200, {
        ...attempt,
        items: attempt.items.map((item) =>
          item.questionId === "q3" ? { ...item, answerVersion: 2 } : item,
        ),
      }),
    )
    .mockReturnValueOnce(new Promise<Response>((_, reject) => (rejectSubmit = reject)))
    .mockResolvedValueOnce(response(200, { ...attempt, status: "EXPIRED" }))
    .mockResolvedValueOnce(
      response(200, { attemptId: attempt.attemptId, submittedAt, status: "SUBMITTED" }),
    );
  vi.stubGlobal("fetch", fetch);
  renderPage();

  fireEvent.click(await screen.findByRole("button", { name: "Nộp bài" }));
  fireEvent.click(await screen.findByText("Xác nhận nộp", { selector: "button" }));
  expect(screen.getByRole("button", { name: "Đang nộp…" }).matches(":disabled")).toBe(true);
  await act(async () => rejectSubmit(new TypeError("network unavailable")));
  expect(screen.getByRole("alert").textContent).toContain("Chưa nhận được biên nhận");
  await act(async () => window.dispatchEvent(new Event("online")));
  fireEvent.click(screen.getByRole("button", { name: "Thử xác nhận lại" }));

  expect(await screen.findByRole("heading", { name: "Biên nhận nộp bài" })).toBeTruthy();
  const first = fetch.mock.calls[1];
  const retry = fetch.mock.calls[3];
  expect(first[0]).toBe(`http://api.example.test/api/v1/attempts/${attempt.attemptId}/submit`);
  expect(first[1]).toMatchObject({
    method: "POST",
    body: JSON.stringify({ answerVersions: { q3: 2 } }),
    headers: { "Idempotency-Key": expect.any(String), "X-Tenant-Id": "personal" },
  });
  expect(retry[1]).toMatchObject({ body: first[1]?.body, headers: first[1]?.headers });
  expect(screen.queryByRole("timer")).toBeNull();
  expect(screen.queryByRole("button", { name: "Nộp bài" })).toBeNull();
});

it("shows the existing receipt when a submitted attempt is reopened", async () => {
  const fetch = vi.fn().mockResolvedValue(
    response(200, {
      ...attempt,
      status: "SUBMITTED",
      submittedAt: attempt.deadline,
    }),
  );
  vi.stubGlobal("fetch", fetch);
  renderPage();
  expect(await screen.findByRole("heading", { name: "Biên nhận nộp bài" })).toBeTruthy();
  expect(screen.getByText(/17:00/).tagName).toBe("TIME");
  expect(screen.getByRole("link", { name: "Xem kết quả" }).getAttribute("href")).toBe(
    `/attempts/${attempt.attemptId}/result`,
  );
  expect(screen.queryByRole("button", { name: "Nộp bài" })).toBeNull();
  expect(fetch).toHaveBeenCalledTimes(1);
});

const telemetryPath = "/api/v1/telemetry/batch";

function batchEvents(calls: Parameters<typeof fetch>[]): CbtTelemetryEvent[] {
  return calls
    .filter(([url]) => String(url).endsWith(telemetryPath))
    .flatMap(
      ([, init]) => (JSON.parse(String(init?.body)) as { events: CbtTelemetryEvent[] }).events,
    );
}

it.each(["pending", "failed", "disabled"] as const)(
  "autosaves and submits through the real player with telemetry %s",
  async (mode) => {
    mocks.telemetryEnabled = mode !== "disabled";
    setupSubmissionDialog();
    const fetch = vi.fn<typeof globalThis.fetch>(async (url) => {
      const path = String(url);
      if (path.endsWith(telemetryPath)) {
        if (mode === "pending") return new Promise<Response>(() => {});
        return response(500);
      }
      if (path.endsWith("/answers/q3")) {
        return response(200, {
          questionId: "q3",
          statements: { A: false },
          version: 1,
          updatedAt: attempt.serverTime,
        });
      }
      if (path.endsWith("/submit")) {
        return response(200, {
          attemptId: attempt.attemptId,
          submittedAt: attempt.deadline,
          status: "SUBMITTED",
        });
      }
      return response(200);
    });
    vi.stubGlobal("fetch", fetch);
    if (mode === "failed") vi.useFakeTimers();
    const page = renderPage();
    await act(async () => {});
    const radio = screen.getByRole("radio", { name: "Sai" });

    await act(async () => window.dispatchEvent(new Event("pagehide")));
    expect(batchEvents(fetch.mock.calls).map(({ eventType }) => eventType)).toEqual(
      mode === "disabled" ? [] : ["question.opened"],
    );
    if (mode === "failed") {
      await act(async () => vi.advanceTimersByTimeAsync(5000));
      vi.useRealTimers();
      const events = batchEvents(fetch.mock.calls);
      expect(events).toHaveLength(2);
      expect(events[1]).toEqual(events[0]);
    }
    fireEvent.click(radio);
    await screen.findByText(/Đã lưu lúc/);
    fireEvent.click(screen.getByRole("button", { name: "Nộp bài" }));
    fireEvent.click(await screen.findByRole("button", { name: "Xác nhận nộp" }));
    expect(await screen.findByRole("heading", { name: "Biên nhận nộp bài" })).toBeTruthy();
    const answerWrites = fetch.mock.calls.filter(([url]) => String(url).endsWith("/answers/q3"));
    const submissions = fetch.mock.calls.filter(([url]) => String(url).endsWith("/submit"));
    expect(answerWrites).toHaveLength(1);
    expect(answerWrites[0][1]?.body).toBe('{"statements":{"A":false},"expectedVersion":0}');
    expect(submissions).toHaveLength(1);
    expect(submissions[0][1]?.body).toBe('{"answerVersions":{"q3":1}}');
    page.unmount();
    if (mode === "disabled") expect(batchEvents(fetch.mock.calls)).toEqual([]);
  },
);

it("records navigation, answer changes, saved flags and leaving for review and submission", async () => {
  mocks.telemetryEnabled = true;
  setupSubmissionDialog();
  const saved = { questionId: "q3", version: 1, updatedAt: attempt.serverTime };
  const resumed: StudentAttempt = {
    ...attempt,
    review: { open: false, flaggedQuestionIds: ["q3"] },
    items: [
      { ...attempt.items[0], answer: { ...saved, statements: { A: false } } },
      ...attempt.items.slice(1),
    ],
  };
  let flaggedQuestionIds = ["q3"];
  const fetch = vi.fn<typeof globalThis.fetch>(async (url, init) => {
    const path = String(url);
    if (path.endsWith(telemetryPath)) return new Response(null, { status: 202 });
    if (path.includes("/question-flags/")) {
      flaggedQuestionIds = JSON.parse(String(init?.body)).enabled ? ["q3"] : [];
      return response(200, { open: false, flaggedQuestionIds });
    }
    if (path.endsWith("/reviews/current")) {
      return response(200, { open: JSON.parse(String(init?.body)).enabled, flaggedQuestionIds });
    }
    if (path.includes("/answers/")) {
      const { expectedVersion, ...value } = JSON.parse(String(init?.body));
      return response(200, {
        ...saved,
        questionId: path.endsWith("/q3") ? "q3" : "q1",
        version: expectedVersion + 1,
        ...value,
      });
    }
    return response(200, resumed);
  });
  vi.stubGlobal("fetch", fetch);
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Đánh dấu câu", pressed: true }));
  await screen.findByRole("button", { name: "Đánh dấu câu", pressed: false });
  fireEvent.click(screen.getByRole("radio", { name: "Đúng" }));
  await screen.findByText(/Đã lưu lúc/);
  fireEvent.click(screen.getByRole("button", { name: "Câu sau" }));
  fireEvent.click(screen.getByRole("radio", { name: /phương án A/ }));
  await screen.findByText(/Đã lưu lúc/);
  fireEvent.click(screen.getByRole("button", { name: "Câu sau" }));
  fireEvent.click(screen.getByRole("button", { name: "Câu trước" }));
  fireEvent.click(screen.getByRole("button", { name: "Câu 1, đã trả lời" }));
  fireEvent.click(screen.getByRole("button", { name: "Đánh dấu câu", pressed: false }));
  await screen.findByRole("button", { name: "Đánh dấu câu", pressed: true });
  fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  fireEvent.click(await screen.findByRole("button", { name: "Câu 1 đã trả lời đã đánh dấu" }));
  fireEvent.click(screen.getByRole("button", { name: "Câu 3, chưa trả lời" }));
  fireEvent.click(screen.getByRole("button", { name: "Nộp bài" }));
  await screen.findByRole("button", { name: "Xác nhận nộp" });

  await act(async () => window.dispatchEvent(new Event("pagehide")));
  const events = batchEvents(fetch.mock.calls);
  expect(events.map(({ eventType, questionId }) => [eventType, questionId])).toEqual([
    ["question.opened", "q3"],
    ["question.flagged", "q3"],
    ["answer.changed", "q3"],
    ["question.opened", "q1"],
    ["answer.selected", "q1"],
    ["question.opened", "q2"],
    ["question.skipped", "q2"],
    ["question.opened", "q1"],
    ["question.revisited", "q1"],
    ["question.opened", "q3"],
    ["question.revisited", "q3"],
    ["question.flagged", "q3"],
    ["question.opened", "q3"],
    ["question.revisited", "q3"],
    ["question.opened", "q2"],
    ["question.revisited", "q2"],
    ["question.skipped", "q2"],
  ]);
  expect(events[1].payload).toMatchObject({ flagged: false });
  expect(events[2].payload).toMatchObject({ from: "A", to: "A" });
  expect(events[4].payload).toMatchObject({ value: "A" });
  expect(events[11].payload).toMatchObject({ flagged: true });
  expect(events[13].payload).toMatchObject({ revisitCount: 2 });
  expect(JSON.stringify(events)).not.toContain("statements");
});
