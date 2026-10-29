import { describe, expect, it } from "vitest";
import { addItem, moveItem, removeItem, compositionTotals } from "./composition";
import type { AssessmentItem } from "./api";
import type { Question } from "../questions/api";
const item = (id: string, points = 1): AssessmentItem => ({
  questionId: id,
  questionVersion: 1,
  latestQuestionVersion: 1,
  points,
  position: 1,
  eligibility: "NOT_FOUND",
  question: null,
});
describe("composition", () => {
  it("moves within bounds and removes without mutating input", () => {
    const list = [item("a"), item("b"), item("c")];
    expect(moveItem(list, 0, -1)).toBe(list);
    expect(moveItem(list, 2, 1)).toBe(list);
    expect(moveItem(list, 1, -1).map((i) => i.questionId)).toEqual(["b", "a", "c"]);
    expect(moveItem(list, 0, 1).map((i) => i.questionId)).toEqual(["b", "a", "c"]);
    expect(removeItem(list, 1).map((i) => i.questionId)).toEqual(["a", "c"]);
    expect(list).toHaveLength(3);
  });
  it("deduplicates any revision and caps 200 items", () => {
    const list = [item("a")];
    expect(addItem(list, { id: "a", version: 2 } as Question)).toBe(list);
    const full = Array.from({ length: 200 }, (_, i) => item(String(i)));
    expect(addItem(full, { id: "new" } as Question)).toBe(full);
  });
  it("rounds totals and handles unavailable content", () => {
    expect(compositionTotals([item("a", 0.1), item("b", 0.2)])).toEqual({
      itemCount: 2,
      totalPoints: 0.3,
      totalExpectedTimeSeconds: 0,
    });
    expect(compositionTotals([]).totalPoints).toBe(0);
  });
});
