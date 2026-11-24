import type { BlueprintCellInput, BlueprintGeneration, BlueprintLevel } from "./api";
export const cognitiveLevelLabels: Record<BlueprintLevel, string> = {
  NHAN_BIET: "Nhận biết",
  THONG_HIEU: "Thông hiểu",
  VAN_DUNG: "Vận dụng",
  VAN_DUNG_CAO: "Vận dụng cao",
};
export function blueprintTotals(cells: BlueprintCellInput[]) {
  return {
    cellCount: cells.length,
    questionCount: cells.reduce((total, cell) => total + cell.questionCount, 0),
  };
}
export function validateCells(cells: BlueprintCellInput[]): Record<number, string> {
  const errors: Record<number, string> = {};
  const seen = new Set<string>();
  cells.forEach((cell, index) => {
    const key = `${cell.conceptId}:${cell.cognitiveLevel}`;
    if (seen.has(key)) errors[index] = "Khái niệm và mức độ này đã có trong ma trận.";
    else if (!cell.conceptId) errors[index] = "Vui lòng chọn khái niệm.";
    else if (
      !Number.isInteger(cell.questionCount) ||
      cell.questionCount < 1 ||
      cell.questionCount > 200
    )
      errors[index] = "Số câu phải là số nguyên từ 1 đến 200.";
    seen.add(key);
  });
  if (cells.length > 50) errors[50] = "Ma trận có tối đa 50 ô.";
  if (blueprintTotals(cells).questionCount > 200)
    errors[0] ??= "Tổng số câu không được vượt quá 200.";
  if (!cells.length) errors[0] = "Vui lòng thêm ít nhất một ô ma trận.";
  return errors;
}
export function shortfallMessages(generation: BlueprintGeneration): string[] {
  return generation.cells
    .filter((cell) => cell.shortfall > 0)
    .map(
      (cell) =>
        `Thiếu ${cell.shortfall} câu ${cognitiveLevelLabels[cell.cognitiveLevel]} — ${cell.concept?.name ?? "Khái niệm không còn hiển thị"} (có ${cell.available}/${cell.requested}).`,
    );
}
export const cognitiveLevels = Object.keys(cognitiveLevelLabels) as BlueprintLevel[];
/**
 * Keeps cell order identical to what the matrix shows (concept rows top-down, levels left-right),
 * because the server selects questions in cell order when a question matches several cells.
 */
export function orderCells<T extends BlueprintCellInput & { position: number }>(cells: T[]): T[] {
  const conceptOrder = new Map<string, number>();
  for (const cell of cells)
    if (!conceptOrder.has(cell.conceptId)) conceptOrder.set(cell.conceptId, conceptOrder.size);
  return cells
    .map((cell, index) => ({ cell, index }))
    .sort(
      (a, b) =>
        conceptOrder.get(a.cell.conceptId)! - conceptOrder.get(b.cell.conceptId)! ||
        cognitiveLevels.indexOf(a.cell.cognitiveLevel) -
          cognitiveLevels.indexOf(b.cell.cognitiveLevel) ||
        a.index - b.index,
    )
    .map(({ cell }, index) => ({ ...cell, position: index + 1 }));
}
export type MatrixRow<T> = {
  conceptId: string;
  cells: Partial<Record<BlueprintLevel, { cell: T; index: number }>>;
  total: number;
};
/** Groups cells into one row per concept; `index` points back into the flat cell list. */
export function matrixRows<T extends BlueprintCellInput>(cells: T[]): MatrixRow<T>[] {
  const rows = new Map<string, MatrixRow<T>>();
  cells.forEach((cell, index) => {
    const row = rows.get(cell.conceptId) ?? { conceptId: cell.conceptId, cells: {}, total: 0 };
    row.cells[cell.cognitiveLevel] ??= { cell, index };
    row.total += Number.isFinite(cell.questionCount) ? cell.questionCount : 0;
    rows.set(cell.conceptId, row);
  });
  return [...rows.values()];
}
export function levelTotals(cells: BlueprintCellInput[]): Record<BlueprintLevel, number> {
  const totals = Object.fromEntries(cognitiveLevels.map((level) => [level, 0])) as Record<
    BlueprintLevel,
    number
  >;
  for (const cell of cells)
    totals[cell.cognitiveLevel] += Number.isFinite(cell.questionCount) ? cell.questionCount : 0;
  return totals;
}
