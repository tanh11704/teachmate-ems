// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import type { PracticeStep } from "./api";
import { AdaptivePracticePage, MasteryBars } from "./AdaptivePracticePage";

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
});

it("shows the chosen item, grades the answer server-side and moves on", async () => {
  const fetchMock = vi
    .fn()
    .mockResolvedValueOnce(new Response(JSON.stringify(step({}))))
    .mockResolvedValueOnce(
      new Response(
        JSON.stringify(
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
      ),
    );
  vi.stubGlobal("fetch", fetchMock);
  render(<AdaptivePracticePage />);

  expect(await screen.findByText("Tiệm cận đứng là")).toBeTruthy();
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
