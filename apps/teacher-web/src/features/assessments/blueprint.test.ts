import { describe, expect, it } from "vitest";
import {
  blueprintTotals,
  levelTotals,
  matrixRows,
  orderCells,
  shortfallMessages,
  validateCells,
} from "./blueprint";
import type { BlueprintCellInput, BlueprintGeneration } from "./api";
const cell: BlueprintCellInput = {
  conceptId: "concept-a",
  cognitiveLevel: "VAN_DUNG",
  questionCount: 5,
};
describe("blueprint rules", () => {
  it("counts cells and requested questions", () => {
    expect(blueprintTotals([cell, { ...cell, questionCount: 3 }])).toEqual({
      cellCount: 2,
      questionCount: 8,
    });
  });
  it("validates duplicates, totals, limits and noninteger counts", () => {
    expect(validateCells([cell])).toEqual({});
    expect(validateCells([cell, cell])[1]).toContain("đã có");
    for (const questionCount of [0, 201, 1.5, NaN])
      expect(validateCells([{ ...cell, questionCount }])[0]).toContain("Số câu");
    expect(
      validateCells([
        { ...cell, questionCount: 200 },
        { ...cell, conceptId: "b", questionCount: 1 },
      ])[0],
    ).toContain("200");
    expect(validateCells([])[0]).toContain("ít nhất");
    expect(
      validateCells(
        Array.from({ length: 51 }, (_, i) => ({ ...cell, conceptId: String(i), questionCount: 1 })),
      )[50],
    ).toContain("50");
  });
  it("explains only missing cells with concept and level", () => {
    const generation = {
      cells: [
        {
          position: 1,
          conceptId: "a",
          concept: { name: "Đạo hàm" },
          cognitiveLevel: "VAN_DUNG",
          requested: 5,
          available: 3,
          selected: 3,
          shortfall: 2,
        },
      ],
    } as BlueprintGeneration;
    expect(shortfallMessages(generation)).toEqual(["Thiếu 2 câu Vận dụng — Đạo hàm (có 3/5)."]);
    expect(
      shortfallMessages({
        ...generation,
        cells: generation.cells.map((cell) => ({ ...cell, shortfall: 0 })),
      }),
    ).toEqual([]);
  });
  it("orders cells by concept rows then cognitive level and groups them into matrix rows", () => {
    const cells = [
      { ...cell, position: 1, conceptId: "b", cognitiveLevel: "VAN_DUNG" as const },
      { ...cell, position: 2, conceptId: "a", cognitiveLevel: "THONG_HIEU" as const },
      { ...cell, position: 3, conceptId: "b", cognitiveLevel: "NHAN_BIET" as const },
    ];
    const ordered = orderCells(cells);
    expect(ordered.map((c) => [c.conceptId, c.cognitiveLevel, c.position])).toEqual([
      ["b", "NHAN_BIET", 1],
      ["b", "VAN_DUNG", 2],
      ["a", "THONG_HIEU", 3],
    ]);
    const rows = matrixRows(ordered);
    expect(rows.map((row) => [row.conceptId, row.total])).toEqual([
      ["b", 10],
      ["a", 5],
    ]);
    expect(rows[0].cells.VAN_DUNG?.index).toBe(1);
    expect(levelTotals([...ordered, { ...cell, questionCount: NaN }])).toEqual({
      NHAN_BIET: 5,
      THONG_HIEU: 5,
      VAN_DUNG: 5,
      VAN_DUNG_CAO: 0,
    });
  });
});
