import type { ExtractedQuestion, QuestionImport } from "./api";
export function pageGroups(candidates: ExtractedQuestion[]) {
  const groups = new Map<number | null, number[]>();
  candidates.forEach((q, i) => groups.set(q.pageStart, [...(groups.get(q.pageStart) ?? []), i]));
  return [...groups]
    .sort(([a], [b]) => (a === null ? 1 : b === null ? -1 : a - b))
    .map(([page, indexes]) => ({ page, indexes }));
}
export function matchesFilter(q: ExtractedQuestion, filter: string) {
  return (
    filter === "all" ||
    filter === q.status ||
    (filter === "unresolved" &&
      q.status === "PENDING" &&
      (q.unresolved.length > 0 || !!q.duplicateOf)) ||
    (filter === "ready" && q.status === "PENDING" && q.unresolved.length === 0 && !q.duplicateOf)
  );
}
export function confidenceClass(score: number) {
  return score >= 0.8
    ? "bg-success/10 text-success"
    : score >= 0.5
      ? "bg-attention/20 text-ink"
      : "bg-danger-soft text-danger";
}
export function processingLabel(batch: QuestionImport) {
  if (batch.status === "PROCESSING") {
    try {
      const checkpoint: unknown = JSON.parse(batch.checkpoint);
      if (checkpoint && typeof checkpoint === "object" && "stage" in checkpoint) {
        const stage =
          checkpoint.stage === "READING"
            ? "Đang đọc tài liệu"
            : checkpoint.stage === "SEGMENTING"
              ? "Đang tách câu hỏi"
              : "Đang xử lý";
        const block =
          "blockIndex" in checkpoint &&
          typeof checkpoint.blockIndex === "number" &&
          Number.isFinite(checkpoint.blockIndex)
            ? ` (khối ${checkpoint.blockIndex})`
            : "";
        return `${stage}${block}…`;
      }
    } catch {
      /* Polling can receive a checkpoint from an older parser. */
    }
    return "Đang xử lý…";
  }
  return {
    QUEUED: "Đang chờ xử lý",
    REVIEW_REQUIRED: "Cần giáo viên duyệt",
    COMPLETED: "Hoàn tất",
    FAILED: "Xử lý thất bại",
  }[batch.status];
}

export function duplicateLabel(duplicateOf: string) {
  const match = /^candidate:(\d+)$/.exec(duplicateOf);
  return match
    ? `Trùng câu ${Number(match[1]) + 1} trong bản nhập này`
    : "Trùng câu đã có trong ngân hàng";
}
