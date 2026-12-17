import type { ReactNode } from "react";
import { Button } from "@teachmate/ui";
import { AlertIcon } from "./icons";
import type { ReviewWorkspace } from "./useAttemptReview";

export function ReviewSaveIcon({ pending, children }: { pending: boolean; children: ReactNode }) {
  return (
    <span className="inline-flex size-5 shrink-0 items-center justify-center">
      {pending ? (
        <>
          <span
            aria-hidden="true"
            className="size-4 rounded-full border-2 border-current border-t-transparent motion-safe:animate-spin"
          />
          <span role="status" className="sr-only">
            Đang lưu trạng thái…
          </span>
        </>
      ) : (
        children
      )}
    </span>
  );
}

export function ReviewSaveError({ message }: { message: string }) {
  return (
    <p role="alert" className="text-danger mt-2 flex min-w-0 items-start gap-2 text-sm">
      <AlertIcon /> <span className="wrap-anywhere min-w-0">{message}</span>
    </p>
  );
}

export function ReviewModeError({ review, locked }: { review: ReviewWorkspace; locked: boolean }) {
  if (review.modeFeedback?.status !== "error") return null;
  return (
    <div className="min-w-0">
      <ReviewSaveError message={`Chưa lưu được chế độ xem lại. ${review.modeFeedback.message}`} />
      {!locked && (
        <Button
          type="button"
          className="action-link min-h-11 w-full px-2 text-sm sm:w-auto"
          onClick={review.retryMode}
        >
          Thử lại lưu chế độ xem lại
        </Button>
      )}
    </div>
  );
}
