import type { ExtractedQuestion, ImportField, QuestionImport, SaveQuestionInput } from "./api";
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
    EXPIRED: "Đã hết hạn lưu trữ",
  }[batch.status];
}

export function duplicateLabel(duplicateOf: string) {
  const match = /^candidate:(\d+)$/.exec(duplicateOf);
  return match
    ? `Trùng câu ${Number(match[1]) + 1} trong bản nhập này`
    : "Trùng câu đã có trong ngân hàng";
}

export const shortFieldNames: Record<ImportField, string> = {
  content: "Nội dung",
  type: "Loại câu",
  options: "Phương án",
  mediaFormula: "Ảnh/công thức",
  answer: "Đáp án",
  taxonomy: "Phân loại",
};

/** Why the extractor could not resolve a field, shown until the teacher checks it. */
export const unresolvedReasons: Record<ImportField, string> = {
  content: "Nội dung có thể thiếu phần dẫn chung hoặc có cấu trúc chưa hỗ trợ. Đối chiếu bản gốc.",
  type: "Không xác định chắc loại câu. Chọn lại loại câu ở form.",
  options: "Không tách đủ các phương án. Kiểm tra lại từng phương án.",
  mediaFormula: "Có ảnh hoặc công thức chưa chuyển đổi được. Đối chiếu bản gốc.",
  answer: "Tài liệu không ghi đáp án rõ ràng hoặc đáp án mâu thuẫn.",
  taxonomy: "Mức nhận thức và khái niệm luôn cần giáo viên gán.",
};

/** A blocking problem in the teacher's current draft that prevents checking a field. */
export function fieldProblem(
  field: ImportField,
  draft: SaveQuestionInput | null,
  hasLockedConcepts = false,
): string | null {
  if (!draft) return null;
  if (field === "answer") {
    if (draft.type === "MULTIPLE_CHOICE" && !draft.answerItems.some((item) => item.correct))
      return "Chưa có đáp án đúng. Chọn phương án đúng ở form bên dưới.";
    if (draft.type === "SHORT_ANSWER" && !draft.shortAnswer?.trim())
      return "Chưa có đáp án. Nhập đáp án ngắn ở form bên dưới.";
    if (draft.type === "ESSAY" && !draft.gradingGuide?.trim())
      return "Chưa có hướng dẫn chấm. Nhập hướng dẫn chấm ở form bên dưới.";
    return null;
  }
  if (field === "taxonomy") {
    const missing = [
      ...(draft.subject.trim() ? [] : ["môn học"]),
      ...(hasLockedConcepts || draft.concepts.length ? [] : ["ít nhất một khái niệm"]),
    ];
    return missing.length
      ? `Chưa có ${missing.join(" và ")}. Nhập ở cuối form, hoặc gán hàng loạt bằng "Phân loại các câu đã chọn".`
      : null;
  }
  return null;
}

/** How many pending candidates still need each field resolved. */
export function unresolvedCounts(candidates: ExtractedQuestion[]) {
  const pending = candidates.filter((q) => q.status === "PENDING");
  const counts = new Map<ImportField, number>();
  for (const q of pending) for (const f of q.unresolved) counts.set(f, (counts.get(f) ?? 0) + 1);
  return { pending: pending.length, counts };
}
