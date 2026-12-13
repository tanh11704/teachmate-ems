// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import { afterEach, expect, it, vi } from "vitest";
import type { ExamAnswerApi, StudentAttempt, StudentAttemptAnswer } from "./api";
import { ExamWorkspace } from "./ExamWorkspace";
import { useAnswerDrafts } from "./useAnswerDrafts";
import { useAttemptReview } from "./useAttemptReview";

const time = "2026-12-04T09:35:00Z";
const attempt: StudentAttempt = {
  attemptId: "a1",
  assignmentId: "a2",
  attemptNumber: 1,
  maxAttempts: 1,
  status: "IN_PROGRESS",
  startedAt: "2026-12-04T09:30:00Z",
  deadline: "2026-12-04T10:00:00Z",
  serverTime: time,
  durationSeconds: 1800,
  title: "Ôn tập",
  assessmentType: "HOMEWORK",
  items: [
    {
      position: 1,
      questionId: "short",
      type: "SHORT_ANSWER",
      shortAnswerMaxLength: 4,
      content: "Viết kết quả.",
      options: [],
      expectedTimeSeconds: 60,
    },
    {
      position: 2,
      questionId: "tf",
      type: "TRUE_FALSE",
      content: "Đánh giá các mệnh đề.",
      options: [
        { itemKey: "A", content: "Mệnh đề A" },
        { itemKey: "C", content: "Mệnh đề C" },
      ],
      expectedTimeSeconds: 120,
    },
    {
      position: 3,
      questionId: "mc",
      type: "MULTIPLE_CHOICE",
      content: "Chọn kết quả.",
      options: [
        { itemKey: "B", content: "Một nửa" },
        { itemKey: "C", content: "Một phần tư" },
      ],
      expectedTimeSeconds: 90,
    },
    {
      position: 4,
      questionId: "essay",
      type: "ESSAY",
      content: "Giải thích cách làm.",
      options: [],
      expectedTimeSeconds: 180,
    },
  ],
};

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

function apiFixture() {
  return {
    saveAnswer: vi.fn<ExamAnswerApi["saveAnswer"]>(
      async (_attempt, questionId, { expectedVersion, ...answer }) => ({
        ...answer,
        questionId,
        updatedAt: time,
        version: expectedVersion + 1,
      }),
    ),
    clearAnswer: vi.fn<ExamAnswerApi["clearAnswer"]>(
      async (_attempt, questionId, expectedVersion) => ({
        questionId,
        updatedAt: time,
        version: expectedVersion + 1,
      }),
    ),
  };
}

function renderWorkspace(api: ExamAnswerApi, data = attempt) {
  function Harness() {
    const workspace = useAnswerDrafts(data, api);
    const review = useAttemptReview(
      data,
      { setReviewOpen: vi.fn(), setQuestionFlag: vi.fn() },
      workspace.locked,
      workspace.lock,
    );
    return (
      <ExamWorkspace
        attempt={data}
        session={{
          accessToken: "test-access",
          expiresAt: "2099-01-01T00:00:00Z",
          user: {
            id: "test-student",
            email: "student@example.invalid",
            avatarUrl: "",
            memberships: [],
          },
        }}
        tenantId="test-tenant"
        workspace={workspace}
        review={review}
      />
    );
  }
  return render(<Harness />);
}

function next() {
  fireEvent.click(screen.getByRole("button", { name: "Câu sau" }));
}

function previous() {
  fireEvent.click(screen.getByRole("button", { name: "Câu trước" }));
}

function textInput() {
  return screen.getByRole<HTMLInputElement>("textbox", { name: "Câu trả lời của bạn" });
}

it("flushes a short draft once on blur and navigation and focuses the new heading", async () => {
  const api = apiFixture();
  renderWorkspace(api);
  fireEvent.change(textInput(), { target: { value: "1," } });
  await act(async () => {
    fireEvent.blur(textInput());
    next();
  });
  expect(api.saveAnswer).toHaveBeenCalledExactlyOnceWith("a1", "short", {
    text: "1,",
    expectedVersion: 0,
  });
  expect(document.activeElement).toBe(screen.getByRole("heading", { name: "Câu 2 trên 4" }));
  previous();
  expect(textInput().value).toBe("1,");
  expect(screen.getByText("Đã lưu lúc 16:35")).toBeTruthy();
});

it("saves on navigation without blur, Enter saves once, and removing text never sends an empty PUT", async () => {
  const api = apiFixture();
  renderWorkspace(api);
  fireEvent.change(textInput(), { target: { value: "-" } });
  next();
  expect(api.saveAnswer).toHaveBeenNthCalledWith(1, "a1", "short", {
    text: "-",
    expectedVersion: 0,
  });
  previous();
  fireEvent.change(textInput(), { target: { value: "-1,5" } });
  await act(async () => {
    fireEvent.keyDown(textInput(), { key: "Enter" });
    fireEvent.blur(textInput());
  });
  expect(api.saveAnswer).toHaveBeenNthCalledWith(2, "a1", "short", {
    text: "-1,5",
    expectedVersion: 1,
  });
  expect(api.saveAnswer).toHaveBeenCalledTimes(2);
  fireEvent.change(textInput(), { target: { value: "" } });
  fireEvent.blur(textInput());
  expect(api.clearAnswer).toHaveBeenCalledExactlyOnceWith("a1", "short", 2);
  expect(await screen.findByText("Đã lưu lúc 16:35")).toBeTruthy();
});

it("sanitizes pasted text before applying the snapshot length limit", async () => {
  const api = apiFixture();
  renderWorkspace(api);
  const input = textInput();
  fireEvent.change(input, { target: { value: "1,2" } });
  input.setSelectionRange(0, 1);
  fireEvent.paste(input, { clipboardData: { getData: () => "  -a5" } });
  expect(input.value).toBe("-5,2");
  expect(api.saveAnswer).not.toHaveBeenCalled();
  fireEvent.blur(input);
  expect(api.saveAnswer).toHaveBeenCalledExactlyOnceWith("a1", "short", {
    text: "-5,2",
    expectedVersion: 0,
  });
  expect(await screen.findByText("Đã lưu lúc 16:35")).toBeTruthy();
});

it("remembers partial true-false selections and counts them once all keys are set", async () => {
  const api = apiFixture();
  renderWorkspace(api);
  next();
  fireEvent.click(
    within(screen.getByRole("group", { name: "Ý A" })).getByRole("radio", {
      name: "Đúng",
      description: "Mệnh đề A",
    }),
  );
  expect(api.saveAnswer).toHaveBeenCalledExactlyOnceWith("a1", "tf", {
    statements: { A: true },
    expectedVersion: 0,
  });
  expect(screen.getByRole("button", { name: "Câu 2, đang làm" })).toBeTruthy();
  expect(screen.getByText("Đã trả lời 0/3")).toBeTruthy();
  next();
  previous();
  expect(
    within(screen.getByRole("group", { name: "Ý A" })).getByRole("radio", {
      name: "Đúng",
      checked: true,
    }),
  ).toBeTruthy();
  fireEvent.click(
    within(screen.getByRole("group", { name: "Ý C" })).getByRole("radio", { name: "Sai" }),
  );
  expect(screen.getByText("Đã trả lời 1/3")).toBeTruthy();
  await screen.findByText("Đã lưu lúc 16:35");
  expect(api.saveAnswer).toHaveBeenNthCalledWith(2, "a1", "tf", {
    statements: { A: true, C: false },
    expectedVersion: 1,
  });
});

it("keeps failed edits in memory across navigation and retries only when asked", async () => {
  const api = apiFixture();
  api.saveAnswer.mockRejectedValueOnce(
    new ApiError(403, { detail: "Bạn không có quyền làm bài này." }),
  );
  renderWorkspace(api);
  fireEvent.change(textInput(), { target: { value: "12" } });
  next();
  await screen.findByRole("button", { name: "Câu 1, chưa lưu" });
  previous();
  expect(textInput().value).toBe("12");
  expect(screen.getByText("Bạn không có quyền làm bài này.")).toBeTruthy();
  expect(api.saveAnswer).toHaveBeenCalledTimes(1);
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(await screen.findByText("Đã lưu lúc 16:35")).toBeTruthy();
  expect(api.saveAnswer).toHaveBeenNthCalledWith(2, "a1", "short", {
    text: "12",
    expectedVersion: 0,
  });
});

it("retries a failed clear as DELETE while keeping the draft empty", async () => {
  const api = apiFixture();
  api.clearAnswer.mockRejectedValueOnce(new ApiError(0, { detail: "Kết nối gián đoạn." }));
  const data = {
    ...attempt,
    items: attempt.items.map((item) =>
      item.type === "SHORT_ANSWER"
        ? {
            ...item,
            answer: { questionId: "short", version: 1, updatedAt: time, text: "1," },
          }
        : item,
    ),
  };
  renderWorkspace(api, data);
  expect(textInput().value).toBe("1,");
  fireEvent.click(screen.getByRole("button", { name: "Xóa câu trả lời" }));
  expect(textInput().value).toBe("");
  fireEvent.click(await screen.findByRole("button", { name: "Thử lại" }));
  await screen.findByText("Đã lưu lúc 16:35");
  expect(api.clearAnswer).toHaveBeenCalledTimes(2);
  expect(api.saveAnswer).not.toHaveBeenCalled();
});

it("clears a short answer in one click even if blur just started saving", async () => {
  const api = apiFixture();
  let finish!: (answer: StudentAttemptAnswer) => void;
  api.saveAnswer.mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        finish = resolve;
      }),
  );
  renderWorkspace(api);
  fireEvent.change(textInput(), { target: { value: "1," } });
  fireEvent.blur(textInput());
  fireEvent.click(screen.getByRole("button", { name: "Xóa câu trả lời" }));
  expect(textInput().value).toBe("");
  expect(api.clearAnswer).not.toHaveBeenCalled();
  await act(async () => finish({ questionId: "short", text: "1,", version: 1, updatedAt: time }));
  expect(api.clearAnswer).toHaveBeenCalledExactlyOnceWith("a1", "short", 1);
});

it("locks all input kinds on deadline conflict and keeps navigation available", async () => {
  const api = apiFixture();
  api.saveAnswer.mockRejectedValueOnce(new ApiError(409, { code: "ATTEMPT_NOT_IN_PROGRESS" }));
  renderWorkspace(api);
  fireEvent.change(textInput(), { target: { value: "-" } });
  fireEvent.keyDown(textInput(), { key: "Enter" });
  expect(await screen.findByRole("alert")).toBeTruthy();
  expect(textInput().readOnly).toBe(true);
  expect(screen.getByRole("button", { name: "Câu 1, chưa lưu" })).toBeTruthy();
  expect(screen.getByText("Đã trả lời 0/3")).toBeTruthy();
  next();
  expect(screen.getAllByRole("radio").every((input) => input.matches(":disabled"))).toBe(true);
  next();
  expect(screen.getAllByRole("radio").every((input) => input.matches(":disabled"))).toBe(true);
  next();
  expect(screen.getByText("Giải thích cách làm.")).toBeTruthy();
  expect(screen.getByText("Câu tự luận chưa hỗ trợ trả lời trực tuyến.")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Xóa câu trả lời" })).toBeNull();
  expect(screen.queryByRole("textbox")).toBeNull();
  expect(api.saveAnswer).toHaveBeenCalledTimes(1);
});

it("marks a queued answer as unsaved when an earlier write locks the attempt", async () => {
  const api = apiFixture();
  let reject!: (failure: ApiError) => void;
  api.saveAnswer.mockImplementationOnce(
    () =>
      new Promise((_, fail) => {
        reject = fail;
      }),
  );
  renderWorkspace(api);
  next();
  next();
  fireEvent.click(screen.getByRole("radio", { name: /Một nửa/ }));
  fireEvent.click(screen.getByRole("radio", { name: /Một phần tư/ }));
  await act(async () => reject(new ApiError(409, { code: "ATTEMPT_NOT_IN_PROGRESS" })));
  expect(api.saveAnswer).toHaveBeenCalledTimes(1);
  expect(screen.getByRole("button", { name: "Câu 3, chưa lưu" })).toBeTruthy();
  expect(screen.getByText("Đã trả lời 0/3")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Xem lại bài làm" }));
  const review = screen.getByRole("region", { name: "Xem lại bài làm" });
  expect(within(review).getByRole("button", { name: "Câu 3 chưa lưu" })).toBeTruthy();
});

it("serializes rapid writes to one question without blocking navigation", async () => {
  const api = apiFixture();
  let finish!: (answer: StudentAttemptAnswer) => void;
  api.saveAnswer.mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        finish = resolve;
      }),
  );
  renderWorkspace(api);
  next();
  next();
  fireEvent.click(screen.getByRole("radio", { name: /Một nửa/ }));
  fireEvent.click(screen.getByRole("radio", { name: /Một phần tư/ }));
  expect(screen.getByRole("radio", { name: /Một phần tư/, checked: true })).toBeTruthy();
  expect(api.saveAnswer).toHaveBeenCalledExactlyOnceWith("a1", "mc", {
    selectedKey: "B",
    expectedVersion: 0,
  });
  previous();
  expect(screen.getByText("Đánh giá các mệnh đề.")).toBeTruthy();
  await act(async () =>
    finish({ questionId: "mc", selectedKey: "B", version: 1, updatedAt: time }),
  );
  expect(api.saveAnswer).toHaveBeenNthCalledWith(2, "a1", "mc", {
    selectedKey: "C",
    expectedVersion: 1,
  });
  next();
  expect(screen.getByRole("radio", { name: /Một phần tư/, checked: true })).toBeTruthy();
});

it("autosaves a short answer while focus remains in the input", async () => {
  vi.useFakeTimers();
  const api = apiFixture();
  renderWorkspace(api);
  const input = textInput();
  input.focus();
  fireEvent.change(input, { target: { value: "1" } });
  await act(async () => vi.advanceTimersByTimeAsync(300));
  fireEvent.change(input, { target: { value: "12" } });
  expect(api.saveAnswer).not.toHaveBeenCalled();
  await act(async () => vi.advanceTimersByTimeAsync(600));
  expect(api.saveAnswer).toHaveBeenCalledExactlyOnceWith("a1", "short", {
    text: "12",
    expectedVersion: 0,
  });
  expect(document.activeElement).toBe(input);
  expect(screen.getByText("Đã lưu lúc 16:35")).toBeTruthy();
});

it("replaces queued edits with the server value on conflict and waits for a new edit", async () => {
  const api = apiFixture();
  let reject!: (failure: ApiError) => void;
  api.saveAnswer.mockImplementationOnce(
    () =>
      new Promise((_, fail) => {
        reject = fail;
      }),
  );
  renderWorkspace(api);
  fireEvent.change(textInput(), { target: { value: "1" } });
  fireEvent.keyDown(textInput(), { key: "Enter" });
  fireEvent.change(textInput(), { target: { value: "12" } });
  fireEvent.keyDown(textInput(), { key: "Enter" });
  await act(async () =>
    reject(
      new ApiError(409, {
        code: "ANSWER_VERSION_CONFLICT",
        currentAnswer: { version: 3, answer: { text: "42" }, savedAt: time },
      }),
    ),
  );
  expect(textInput().value).toBe("42");
  expect(screen.getByText("Xung đột")).toBeTruthy();
  expect(screen.getByRole("button", { name: "Câu 1, xung đột" })).toBeTruthy();
  expect(screen.queryByText(/Đã lưu lúc/)).toBeNull();
  expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
  expect(api.saveAnswer).toHaveBeenCalledTimes(1);
  fireEvent.change(textInput(), { target: { value: "43" } });
  fireEvent.keyDown(textInput(), { key: "Enter" });
  expect(await screen.findByText("Đã lưu lúc 16:35")).toBeTruthy();
  expect(api.saveAnswer).toHaveBeenNthCalledWith(2, "a1", "short", {
    text: "43",
    expectedVersion: 3,
  });
});

it("renders safe question and option Markdown, formulae, and image placeholders", () => {
  const content = [
    "Nội dung $x^2$ có <b>chữ đậm thô</b>.",
    "![đồ thị](/api/v1/media/question-images/x/content) ![](/another-image)",
    "[Liên kết không mở](javascript:alert%281%29)",
    '<img src="/raw-image" onerror="alert(1)">',
    "<script>alert(1)</script>",
  ].join("\n\n");
  renderWorkspace(apiFixture(), {
    ...attempt,
    items: [
      {
        ...attempt.items[2],
        content,
        options: [{ itemKey: "B", content: "![hình phương án](/option-image)" }],
      },
    ],
  });
  const article = screen.getByRole("article");
  expect(article.querySelector(".katex")).toBeTruthy();
  expect(article.querySelector("script, img, a, b, [onerror]")).toBeNull();
  expect(screen.getByText("Liên kết không mở").tagName).toBe("SPAN");
  expect(screen.getByText("Hình minh họa: đồ thị (chưa hiển thị trên bài làm)")).toBeTruthy();
  expect(screen.getByText("Hình minh họa (chưa hiển thị trên bài làm)")).toBeTruthy();
  expect(
    screen.getByText("Hình minh họa: hình phương án (chưa hiển thị trên bài làm)"),
  ).toBeTruthy();
});

it("freezes autosave without losing saved answers on 403 GUARDIAN_CONSENT_REQUIRED and allows retry", async () => {
  const api = apiFixture();
  const consentMessage =
    "Bài làm đã lưu được giữ nguyên. Cần người giám hộ xác nhận để tiếp tục; liên hệ giáo viên nếu cần hỗ trợ.";
  api.saveAnswer
    .mockResolvedValueOnce({
      questionId: "mc",
      selectedKey: "B",
      version: 1,
      updatedAt: time,
    })
    .mockRejectedValueOnce(
      new ApiError(403, { code: "GUARDIAN_CONSENT_REQUIRED", detail: consentMessage }),
    )
    .mockResolvedValueOnce({
      questionId: "mc",
      selectedKey: "C",
      version: 2,
      updatedAt: time,
    });

  renderWorkspace(api);
  next();
  next();
  fireEvent.click(screen.getByRole("radio", { name: /Một nửa/ }));
  await screen.findByText(/Đã lưu lúc/);

  fireEvent.click(screen.getByRole("radio", { name: /Một phần tư/ }));
  const alerts = await screen.findAllByRole("alert");
  expect(alerts.some((a) => a.textContent?.includes(consentMessage))).toBe(true);
  expect(screen.getByRole("link", { name: "Đi tới Liên kết phụ huynh" }).getAttribute("href")).toBe(
    "/guardians",
  );
  expect(screen.getByRole("radio", { name: /Một phần tư/, checked: true })).toBeTruthy();

  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  await screen.findByText(/Đã lưu lúc/);
  expect(screen.queryByRole("link", { name: "Đi tới Liên kết phụ huynh" })).toBeNull();
});
