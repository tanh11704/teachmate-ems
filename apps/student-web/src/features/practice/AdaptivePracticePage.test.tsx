// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import type { PracticeStep } from "./api";
import { AdaptivePracticePage, MasteryBars } from "./AdaptivePracticePage";

vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: { accessToken: "test-access-token" } }),
}));

const mastery = [1, 2, 3, 4, 5, 6].map((topicId) => ({
  topicId,
  topic: `Chủ đề ${topicId}`,
  theta: 0,
  thetaSd: 1,
  masteryPct: 60,
  nAnswered: 0,
  weakProb: 0.3,
}));

function step(partial: Partial<PracticeStep>): PracticeStep {
  return {
    nextItem: {
      id: "t2-e1",
      topicId: 2,
      topic: "Đồ thị hàm số",
      level: "easy",
      b: -1.4,
      stem: "Tiệm cận đứng là",
      options: ["x = 3", "x = -3", "y = 2", "x = 2"],
    },
    done: false,
    graded: [],
    pNext: 0.64,
    pNextSource: "stack",
    pNextBakt: 0.6,
    pNextIrt: 0.7,
    mastery,
    trajectory: [],
    selection: { method: "MI-own", score: 0.1 },
    tau: -0.66,
    bankVersion: "test",
    model: { name: "m", use: "demo", nextModel: "stack S2", masteryModel: "irt1pl-hier" },
    ...partial,
  };
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

function jsonResponse(value: unknown, status = 200) {
  return new Response(JSON.stringify(value), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

it("shows the chosen item, grades the answer server-side and moves on", async () => {
  const fetchMock = vi
    .fn()
    .mockResolvedValueOnce(jsonResponse(step({})))
    .mockResolvedValueOnce(
      jsonResponse(
        step({
          graded: [{ itemId: "t2-e1", correct: true, answer: 0 }],
          nextItem: {
            ...step({}).nextItem!,
            id: "t5-m1",
            topic: "Thống kê",
            stem: "Số trung bình",
          },
        }),
      ),
    );
  vi.stubGlobal("fetch", fetchMock);
  render(<AdaptivePracticePage />);

  expect(await screen.findByText("Tiệm cận đứng là")).toBeTruthy();
  expect(fetchMock.mock.calls[0][0]).toBe(
    "http://127.0.0.1:8765/internal/v1/bakt-demo/practice:next",
  );
  expect(fetchMock.mock.calls[0][1].headers.has("Authorization")).toBe(false);
  expect(screen.getByText("64%")).toBeTruthy();
  fireEvent.click(screen.getAllByRole("radio")[0]);
  fireEvent.click(screen.getByRole("button", { name: "Chắc chắn" }));
  fireEvent.click(screen.getByRole("button", { name: "Trả lời" }));

  expect(await screen.findByText("✓ Chính xác")).toBeTruthy();
  const body = JSON.parse(fetchMock.mock.calls[1][1].body as string);
  expect(body.responses[0]).toMatchObject({ itemId: "t2-e1", choice: 0, confidence: 1 });
  fireEvent.click(screen.getByRole("button", { name: "Câu tiếp theo" }));
  await waitFor(() => expect(screen.getByText("Số trung bình")).toBeTruthy());
});

it("sends the session token only to the same-origin hosted route", async () => {
  vi.stubEnv("PROD", true);
  vi.stubEnv("VITE_BAKT_DEMO_URL", "https://other.example.test");
  const fetchMock = vi.fn().mockResolvedValue(jsonResponse(step({})));
  vi.stubGlobal("fetch", fetchMock);
  render(<AdaptivePracticePage />);

  expect(await screen.findByText("Tiệm cận đứng là")).toBeTruthy();
  expect(fetchMock.mock.calls[0][0]).toBe("/api/v1/bakt-demo/practice:next");
  expect(fetchMock.mock.calls[0][1].headers.get("Authorization")).toBe("Bearer test-access-token");
  expect(fetchMock.mock.calls[0][1].credentials).toBe("omit");
});

it("reports an expired hosted session without local instructions", async () => {
  vi.stubEnv("PROD", true);
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue(jsonResponse({}, 401)));
  render(<AdaptivePracticePage />);

  expect((await screen.findByRole("alert")).textContent).toBe(
    "Phiên đăng nhập đã hết hiệu lực. Vui lòng đăng nhập lại.",
  );
});

it("explains when the demo service is down", async () => {
  vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("Failed to fetch")));
  render(<AdaptivePracticePage />);
  expect((await screen.findByRole("alert")).textContent).toContain("bakt-demo-serve");
});

it("flags a weak topic with text, not colour alone", () => {
  render(<MasteryBars rows={[{ ...mastery[0], nAnswered: 3, weakProb: 0.8, masteryPct: 35 }]} />);
  expect(screen.getByText("⚠ Cần ôn")).toBeTruthy();
  expect(screen.getByRole("meter").getAttribute("aria-valuenow")).toBe("35");
});
