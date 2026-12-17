import type {
  AssignmentAttemptSummary,
  ItemOutcome,
  QuestionFeedbackCategory,
  QuestionFeedbackStatus,
  ResultAnswer,
} from "./api";

export const feedbackCategoryLabels: Record<QuestionFeedbackCategory, string> = {
  WRONG_ANSWER_KEY: "Đáp án có thể sai",
  UNCLEAR_CONTENT: "Đề không rõ ràng",
  CONTENT_ERROR: "Lỗi nội dung/chính tả",
  OTHER: "Khác",
};

export const feedbackStatusBadges: Record<
  QuestionFeedbackStatus,
  { label: string; classes: string }
> = {
  OPEN: { label: "Đang mở", classes: "border-attention/45 bg-attention/20 text-ink" },
  RESOLVED: { label: "Đã xử lý", classes: "border-success/30 bg-success/15 text-ink" },
  DISMISSED: { label: "Đã bỏ qua", classes: "border-line bg-app text-muted" },
};

export const outcome = {
  CORRECT: { label: "Đúng", classes: "border-success/30 bg-success/15 text-ink" },
  PARTIALLY_CORRECT: {
    label: "Đúng một phần",
    classes: "border-attention/45 bg-attention/20 text-ink",
  },
  INCORRECT: { label: "Sai", classes: "border-danger/25 bg-danger-soft text-ink" },
  UNANSWERED: { label: "Chưa trả lời", classes: "border-line bg-app text-muted" },
  PENDING_MANUAL_REVIEW: {
    label: "Chờ chấm tay",
    classes: "border-attention/45 bg-attention/20 text-ink",
  },
} satisfies Record<ItemOutcome, { label: string; classes: string }>;

export const badgeClass =
  "inline-block max-w-full wrap-anywhere rounded-full border px-2.5 py-0.5 text-xs font-semibold";
export const resultAction =
  "assessment-button min-h-11 w-full min-w-0 px-3! py-1.5! text-sm enabled:cursor-pointer active:brightness-95 focus-visible:outline-2 disabled:opacity-55";

const decimal = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
export const points = (score: number) => decimal.format(score);

export function scoringBadge(status: AssignmentAttemptSummary["scoringStatus"]) {
  if (status === "GRADED") return { label: "Đã chấm", classes: outcome.CORRECT.classes };
  if (status === "PENDING_MANUAL_REVIEW") return outcome.PENDING_MANUAL_REVIEW;
  return { label: "Chưa có điểm", classes: outcome.UNANSWERED.classes };
}

export function scoreLabel({
  scoringStatus,
  finalScore,
  autoScore,
  maxScore,
}: AssignmentAttemptSummary) {
  if (scoringStatus === "GRADED" && finalScore !== null && maxScore !== null)
    return `${points(finalScore)}/${points(maxScore)}`;
  if (scoringStatus === "PENDING_MANUAL_REVIEW" && autoScore !== null)
    return `Tạm tính ${points(autoScore)}`;
  return "Chưa có điểm";
}

export function answerLabel(answer: ResultAnswer | null) {
  if (!answer) return "Chưa có";
  if ("choiceKey" in answer) return answer.choiceKey;
  if ("text" in answer) return answer.text;
  return Object.entries(answer.statements)
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([key, truth]) => `${key}: ${truth ? "Đúng" : "Sai"}`)
    .join(" · ");
}
