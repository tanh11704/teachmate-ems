import type { Question, QuestionLifecycle } from "./api";

export type LifecyclePermissions = {
  userId: string;
  canAuthor: boolean;
  canReview: boolean;
  canPublish: boolean;
};

export function canEditQuestion(question: Question): boolean {
  return (
    !["ARCHIVED", "PILOT", "CALIBRATED", "PRODUCTION", "RETIRED"].includes(question.lifecycle) &&
    !(question.visibility !== "PRIVATE" && ["REVIEW", "APPROVED"].includes(question.lifecycle))
  );
}

export function availableTransitions(
  question: Pick<Question, "visibility" | "lifecycle" | "authorId">,
  { userId, canAuthor, canReview, canPublish }: LifecyclePermissions,
): { target: QuestionLifecycle; label: string }[] {
  const author = canAuthor && question.authorId === userId;
  if (question.visibility === "LICENSED") return [];
  if (question.visibility === "PRIVATE") {
    if (!author) return [];
    if (question.lifecycle === "DRAFT") return [{ target: "READY", label: "Đánh dấu sẵn sàng" }];
    if (question.lifecycle === "READY") return [{ target: "ARCHIVED", label: "Lưu trữ" }];
    return [];
  }
  if (
    question.lifecycle === "DRAFT" &&
    author &&
    (question.visibility !== "PLATFORM" || canPublish)
  )
    return [{ target: "REVIEW", label: "Gửi duyệt" }];
  if (question.lifecycle === "REVIEW" && canReview) {
    return [
      ...(question.visibility !== "PLATFORM" || question.authorId !== userId
        ? [{ target: "APPROVED" as const, label: "Duyệt" }]
        : []),
      { target: "DRAFT", label: "Trả lại bản nháp" },
    ];
  }
  if (
    question.lifecycle === "APPROVED" &&
    (question.visibility === "ORGANIZATION" ? canReview : canPublish)
  )
    return [{ target: "ARCHIVED", label: "Lưu trữ" }];
  return [];
}
