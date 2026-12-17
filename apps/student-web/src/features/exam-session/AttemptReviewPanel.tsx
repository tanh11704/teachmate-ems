import { useEffect, useRef } from "react";
import { Button } from "@teachmate/ui";
import { ClipboardIcon } from "../assigned-assessments/icons";
import type { StudentAttemptItem } from "./api";
import { ArrowLeftIcon, ArrowRightIcon, FlagIcon } from "./icons";
import { ReviewModeError, ReviewSaveIcon } from "./ReviewSaveFeedback";
import { questionStatus, type AnswerWorkspace } from "./useAnswerDrafts";
import type { ReviewWorkspace } from "./useAttemptReview";

export function AttemptReviewPanel({
  items,
  workspace,
  review,
  onSelect,
}: {
  items: StudentAttemptItem[];
  workspace: AnswerWorkspace;
  review: ReviewWorkspace;
  onSelect: (index?: number) => void;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => heading.current?.focus(), []);

  return (
    <section
      className="border-line bg-paper min-w-0 space-y-4 rounded-xl border p-4 sm:p-5"
      aria-label="Xem lại bài làm"
    >
      <header className="flex min-w-0 flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <h2
            ref={heading}
            tabIndex={-1}
            className="flex items-center gap-2 rounded-sm text-xl font-bold"
          >
            <ClipboardIcon /> Xem lại bài làm
          </h2>
          <p className="text-muted text-sm">
            {workspace.answered}/{workspace.total} câu đã trả lời ·{" "}
            {review.flaggedQuestionIds.length} câu đánh dấu
          </p>
        </div>
        <div className="w-full min-w-0 sm:w-auto sm:max-w-xs">
          <Button
            type="button"
            className="action-link border-line hover:border-brand enabled:hover:bg-brand-soft inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg border px-3 text-sm"
            aria-label="Quay lại câu đang xem"
            onClick={() => onSelect()}
          >
            <ReviewSaveIcon pending={review.modeFeedback?.status === "pending"}>
              <ArrowLeftIcon />
            </ReviewSaveIcon>
            Quay lại câu đang xem
          </Button>
          <ReviewModeError review={review} locked={workspace.locked} />
        </div>
      </header>
      <ol className="grid min-w-0 gap-2 sm:grid-cols-2 lg:grid-cols-3">
        {items.map((item, index) => {
          const flagged = review.flaggedQuestionIds.includes(item.questionId);
          const draft = workspace.drafts[item.questionId];
          const status = draft.status === "saving" ? "đang lưu" : questionStatus(item, draft);
          return (
            <li key={item.questionId} className="min-w-0">
              <Button
                type="button"
                className="border-line bg-app hover:border-brand enabled:hover:bg-brand-soft focus-visible:outline-ink flex min-h-12 w-full min-w-0 flex-wrap items-center justify-between gap-x-2 gap-y-1 rounded-lg border px-3 py-2 text-left text-sm"
                onClick={() => onSelect(index)}
              >
                <span className="inline-flex items-center gap-1 font-semibold">
                  <span className="inline-flex size-5 shrink-0 items-center justify-center">
                    <ArrowRightIcon />
                  </span>
                  Câu {item.position}
                </span>
                <span className="text-muted flex min-w-0 flex-wrap items-center gap-1.5">
                  <span
                    className={`rounded-full px-2 py-0.5 ${status === "đã trả lời" ? "bg-brand-soft text-ink" : "bg-paper"} ${status === "xung đột" ? "border-attention text-ink border" : ""}`}
                  >
                    {status}
                  </span>
                  {flagged && (
                    <span className="inline-flex items-center gap-1">
                      <FlagIcon /> đã đánh dấu
                    </span>
                  )}
                </span>
              </Button>
            </li>
          );
        })}
      </ol>
    </section>
  );
}
