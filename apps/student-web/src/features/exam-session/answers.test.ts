import { describe, expect, it } from "vitest";
import { draftFromAnswer, isAnswered, sanitizeShortAnswer, toRequest } from "./answers";
import type { StudentAttemptItem } from "./api";

const item: StudentAttemptItem = {
  type: "TRUE_FALSE",
  position: 1,
  questionId: "q1",
  content: "Câu hỏi",
  options: [
    { itemKey: "A", content: "Mệnh đề A" },
    { itemKey: "C", content: "Mệnh đề C" },
  ],
  expectedTimeSeconds: 90,
};

describe("answer drafts", () => {
  it.each([
    ["-1,25", "-1,2"],
    ["abc", ""],
    ["1,,2", "1,2"],
    ["--1", "-1"],
    ["1-2", "12"],
    ["1,", "1,"],
    ["-", "-"],
  ])("normalizes %s to the permitted short-answer draft %s", (input, output) => {
    expect(sanitizeShortAnswer(input, 4)).toBe(output);
  });

  it("uses stable option keys and requires every true-false statement for the count", () => {
    const partial = { kind: "trueFalse", statements: { C: false } } as const;
    expect(isAnswered(partial, item)).toBe(false);
    expect(isAnswered({ kind: "trueFalse", statements: { C: false, B: true } }, item)).toBe(false);
    expect(
      isAnswered({ kind: "trueFalse", statements: { A: true, C: false, E: true } }, item),
    ).toBe(false);
    expect(isAnswered({ kind: "trueFalse", statements: { C: false, A: true } }, item)).toBe(true);
    expect(toRequest(partial)).toEqual({ statements: { C: false } });
  });

  it("hydrates the persisted value without version or timestamps in its request", () => {
    const answer = {
      questionId: "q1",
      version: 5,
      updatedAt: "2026-12-04T09:40:00Z",
      statements: { C: false },
    };
    expect(draftFromAnswer({ ...item, answer })).toEqual({
      kind: "trueFalse",
      statements: { C: false },
    });
    expect(draftFromAnswer({ ...item, answer: null })).toBeNull();
    expect(draftFromAnswer({ ...item, answer, type: "ESSAY" })).toBeNull();
  });
});
