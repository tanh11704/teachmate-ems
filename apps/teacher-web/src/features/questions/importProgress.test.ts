import { describe, expect, it } from "vitest";
import { confidenceClass, pageGroups, processingLabel } from "./importProgress";
import type { ExtractedQuestion, QuestionImport } from "./api";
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
