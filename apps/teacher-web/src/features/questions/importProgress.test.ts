import { describe, expect, it } from "vitest";
import {
  confidenceClass,
  fieldProblem,
  pageGroups,
  processingLabel,
  unresolvedCounts,
} from "./importProgress";
import type { ExtractedQuestion, QuestionImport, SaveQuestionInput } from "./api";
describe("import review helpers", () => {
  it("orders pages with unknown last without losing candidate indexes", () => {
    const candidates = [null, 2, 1, 2].map((pageStart) => ({ pageStart }) as ExtractedQuestion);
    expect(pageGroups(candidates)).toEqual([
      { page: 1, indexes: [2] },
      { page: 2, indexes: [1, 3] },
      { page: null, indexes: [0] },
    ]);
  });
  it("handles invalid checkpoints and terminal statuses", () => {
    expect(processingLabel({ status: "PROCESSING", checkpoint: "oops" } as QuestionImport)).toBe(
      "Đang xử lý…",
    );
    expect(
      processingLabel({
        status: "PROCESSING",
        checkpoint: '{"stage":"SEGMENTING"}',
      } as QuestionImport),
    ).toBe("Đang tách câu hỏi…");
    expect(processingLabel({ status: "COMPLETED" } as QuestionImport)).toBe("Hoàn tất");
  });
  it("uses UI-only confidence boundaries", () => {
    expect(confidenceClass(0.8)).toContain("success");
    expect(confidenceClass(0.5)).toContain("attention");
    expect(confidenceClass(0.49)).toContain("danger");
  });
});

it("names duplicates without implying ownership of shared questions", async () => {
  const { duplicateLabel } = await import("./importProgress");
  expect(duplicateLabel("candidate:2")).toBe("Trùng câu 3 trong bản nhập này");
  expect(duplicateLabel("00000000-0000-4000-8000-000000000001")).toBe(
    "Trùng câu đã có trong ngân hàng",
  );
});

describe("unresolved field guidance", () => {
  const draft = {
    type: "MULTIPLE_CHOICE",
    answerItems: [
      { itemKey: "A", content: "1", correct: false },
      { itemKey: "B", content: "2", correct: false },
    ],
    shortAnswer: null,
    gradingGuide: null,
    subject: "toan-12",
    concepts: [],
  } as unknown as SaveQuestionInput;
  it("blocks the answer field until a correct option, short answer or guide exists", () => {
    expect(fieldProblem("answer", draft)).toMatch(/Chưa có đáp án đúng/);
    expect(
      fieldProblem("answer", {
        ...draft,
        answerItems: [{ itemKey: "A", content: "1", correct: true }],
      }),
    ).toBeNull();
    expect(fieldProblem("answer", { ...draft, type: "SHORT_ANSWER", shortAnswer: " " })).toMatch(
      /Nhập đáp án ngắn/,
    );
    expect(fieldProblem("answer", { ...draft, type: "ESSAY", gradingGuide: "" })).toMatch(
      /hướng dẫn chấm/,
    );
    expect(fieldProblem("answer", { ...draft, type: "TRUE_FALSE" })).toBeNull();
  });
  it("names the missing taxonomy parts and ignores fields without draft checks", () => {
    expect(fieldProblem("taxonomy", { ...draft, subject: "" })).toMatch(
      /Chưa có môn học và ít nhất một khái niệm/,
    );
    expect(fieldProblem("taxonomy", { ...draft, concepts: ["Vectơ"] })).toBeNull();
    expect(fieldProblem("content", draft)).toBeNull();
    expect(fieldProblem("answer", null)).toBeNull();
  });
  it("counts unresolved fields only for pending candidates", () => {
    const candidates = [
      { status: "PENDING", unresolved: ["answer", "taxonomy"] },
      { status: "PENDING", unresolved: ["answer"] },
      { status: "VERIFIED", unresolved: ["answer"] },
    ] as ExtractedQuestion[];
    const { pending, counts } = unresolvedCounts(candidates);
    expect(pending).toBe(2);
    expect(counts.get("answer")).toBe(2);
    expect(counts.get("taxonomy")).toBe(1);
  });
});
