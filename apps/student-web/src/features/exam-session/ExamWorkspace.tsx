import { useEffect, useId, useLayoutEffect, useRef } from "react";
import { Link, useInRouterContext } from "react-router-dom";
import type { LoginSession } from "@teachmate/auth";
import { Button } from "@teachmate/ui";
import { TimerIcon } from "../assigned-assessments/icons";
import { AnswerInput } from "./AnswerInput";
import { AttemptReviewPanel } from "./AttemptReviewPanel";
import { QUESTION_LABELS } from "./answers";
import type { StudentAttempt } from "./api";
import { AlertIcon, ArrowLeftIcon, ArrowRightIcon, CheckIcon, FlagIcon } from "./icons";
import { QuestionContent } from "./QuestionContent";
import { QuestionNavigator } from "./QuestionNavigator";
import { ReviewModeError, ReviewSaveError, ReviewSaveIcon } from "./ReviewSaveFeedback";
import type { CbtTelemetryRecorder } from "./telemetry/recorder";
import { useAttemptTelemetry } from "./telemetry/useAttemptTelemetry";
import type { AnswerWorkspace } from "./useAnswerDrafts";
import type { ReviewWorkspace } from "./useAttemptReview";

const pageAction =
  "focus-visible:outline-ink inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg border px-3 py-2 text-sm font-semibold disabled:opacity-45 sm:w-auto";
const saveTime = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  hour: "2-digit",
  minute: "2-digit",
});

type WorkspaceContentProps = {
  items: StudentAttempt["items"];
  workspace: AnswerWorkspace;
  review: ReviewWorkspace;
};

type ExamWorkspaceProps = Omit<WorkspaceContentProps, "items"> & {
  attempt: StudentAttempt;
  session: LoginSession;
  tenantId: string;
  submissionOpen?: boolean;
  telemetryEnabled?: boolean;
};

export function ExamWorkspace({
  attempt,
  session,
  tenantId,
  workspace,
  review,
  submissionOpen = false,
  // TM-70 will supply current analytics eligibility from the server.
  telemetryEnabled = false,
}: ExamWorkspaceProps) {
  const inRouter = useInRouterContext();
  const telemetry = useAttemptTelemetry(session, tenantId, attempt, { enabled: telemetryEnabled });
  const questionId = workspace.current?.questionId;
  const questionVisible = !review.open && !submissionOpen;
  const locked = workspace.locked;

  useLayoutEffect(() => {
    if (!questionId || locked) return;
    if (questionVisible) telemetry.openQuestion(questionId);
    else telemetry.leaveQuestion(questionId);
  }, [locked, questionId, questionVisible, telemetry, telemetryEnabled]);

  return (
    <div className="min-w-0 space-y-4">
      {workspace.locked && (
        <p
          className="border-attention bg-app text-ink sticky top-0 z-10 flex items-start gap-2 rounded-lg border px-4 py-3 text-sm font-semibold"
          role="alert"
        >
          <AlertIcon /> Bài làm đã hết giờ hoặc không còn nhận câu trả lời.
        </p>
      )}
      {!workspace.locked && workspace.consentError && (
        <div
          className="border-attention bg-paper text-ink sticky top-0 z-10 flex flex-wrap items-center justify-between gap-3 rounded-lg border px-4 py-3 text-sm"
          role="alert"
        >
          <span className="flex min-w-0 flex-1 items-start gap-2 font-semibold">
            <AlertIcon />
            <span className="min-w-0 break-words">{workspace.consentError}</span>
          </span>
          {inRouter ? (
            <Link className="action-link text-brand shrink-0 font-semibold" to="/guardians">
              Đi tới Liên kết phụ huynh
            </Link>
          ) : (
            <a className="action-link text-brand shrink-0 font-semibold" href="/guardians">
              Đi tới Liên kết phụ huynh
            </a>
          )}
        </div>
      )}
      <ExamWorkspaceContent
        items={attempt.items}
        workspace={workspace}
        review={review}
        telemetry={telemetry}
      />
    </div>
  );
}

function ExamWorkspaceContent({
  items,
  workspace,
  review,
  telemetry,
}: WorkspaceContentProps & { telemetry: CbtTelemetryRecorder }) {
  const titleId = useId();
  const title = useRef<HTMLHeadingElement>(null);
  const previousIndex = useRef(workspace.index);
  const wasReviewOpen = useRef(review.open);
  const { current, index, locked } = workspace;
  useEffect(() => {
    if (!review.open && (wasReviewOpen.current || previousIndex.current !== index)) {
      title.current?.focus();
    }
    previousIndex.current = index;
    wasReviewOpen.current = review.open;
  }, [index, review.open]);

  if (!current) {
    return (
      <p className="border-line bg-paper text-muted rounded-xl border p-5" role="status">
        Đề này chưa có câu hỏi để hiển thị.
      </p>
    );
  }
  if (review.open) {
    return (
      <AttemptReviewPanel
        items={items}
        workspace={workspace}
        review={review}
        onSelect={(target) => {
          review.setOpen(false);
          workspace.goTo(target ?? workspace.index);
        }}
      />
    );
  }
  const state = workspace.drafts[current.questionId];
  const savedAt = state.saved ? saveTime.format(new Date(state.saved.updatedAt)) : null;
  const flagged = review.flaggedQuestionIds.includes(current.questionId);
  const flagFeedback =
    review.flagFeedback?.questionId === current.questionId ? review.flagFeedback : undefined;
  const flagPending = review.flagFeedback?.status === "pending";

  return (
    <div className="grid min-w-0 gap-4 lg:grid-cols-[minmax(0,1fr)_288px] lg:items-start lg:gap-5">
      <article
        className="border-line bg-paper min-w-0 rounded-xl border p-4 sm:p-5"
        aria-labelledby={titleId}
      >
        <header className="border-line flex min-w-0 flex-wrap items-center gap-2 border-b pb-3">
          <h2
            aria-label={`Câu ${current.position} trên ${items.length}`}
            className="text-ink rounded-sm text-lg font-bold tabular-nums"
            id={titleId}
            ref={title}
            tabIndex={-1}
          >
            Câu {current.position}
            <span className="text-muted text-sm font-medium">/{items.length}</span>
          </h2>
          <span className="bg-brand-soft text-ink rounded-full px-2.5 py-1 text-xs font-semibold">
            {QUESTION_LABELS[current.type]}
          </span>
          {current.expectedTimeSeconds > 0 && (
            <span className="bg-app text-muted inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-medium tabular-nums">
              <TimerIcon /> {current.expectedTimeSeconds} giây dự kiến
            </span>
          )}
        </header>
        <div className="min-w-0 space-y-5 py-4">
          <div className="text-ink min-w-0 text-base leading-7">
            <QuestionContent content={current.content} />
          </div>
          <AnswerInput
            key={current.questionId}
            item={current}
            workspace={workspace}
            recordAnswer={telemetry.answer}
          />
        </div>
        <footer className="border-line space-y-3 border-t pt-3">
          <div>
            <Button
              type="button"
              aria-pressed={flagged}
              aria-disabled={flagPending || undefined}
              className={`${pageAction} hover:border-brand enabled:hover:bg-brand-soft aria-disabled:opacity-60 ${flagged ? "border-brand bg-brand-soft" : "border-line"}`}
              disabled={locked}
              onClick={() => {
                void review.setFlag(current.questionId, !flagged).then((saved) => {
                  if (saved) {
                    telemetry.toggleFlag(
                      current.questionId,
                      saved.flaggedQuestionIds.includes(current.questionId),
                    );
                  }
                });
              }}
            >
              <ReviewSaveIcon pending={flagFeedback?.status === "pending"}>
                <FlagIcon filled={flagged} />
              </ReviewSaveIcon>
              Đánh dấu câu
            </Button>
            {flagFeedback?.status === "error" && <ReviewSaveError message={flagFeedback.message} />}
          </div>
          <ReviewModeError review={review} locked={locked} />
          {!locked && current.type !== "ESSAY" && (
            <div className="min-w-0" role="status" aria-live="polite">
              {state.status === "saving" && (
                <p className="text-muted flex items-center gap-2 text-sm">
                  <span
                    aria-hidden="true"
                    className="border-brand size-4 shrink-0 rounded-full border-2 border-t-transparent motion-safe:animate-spin"
                  />
                  Đang lưu…
                </p>
              )}
              {state.status === "saved" && savedAt && (
                <p className="text-muted flex items-center gap-2 text-sm">
                  <CheckIcon /> Đã lưu lúc {savedAt}
                </p>
              )}
              {state.status === "dirty" && <p className="text-muted text-sm">Bản nháp chưa lưu</p>}
              {state.status === "conflict" && (
                <p className="border-attention bg-app text-ink flex min-w-0 items-start gap-2 rounded-lg border px-3 py-2 text-sm">
                  <AlertIcon />
                  <span className="wrap-anywhere min-w-0">
                    <strong className="block">Xung đột</strong>
                    Câu này vừa được lưu từ một tab hoặc thiết bị khác. Đã tải bản mới nhất. Vui
                    lòng kiểm tra và nhập lại nếu cần.
                  </span>
                </p>
              )}
              {state.status === "restored" && (
                <p className="text-muted text-sm">
                  Thay đổi khi mất kết nối chưa được lưu. Đã tải lại câu trả lời từ máy chủ.
                </p>
              )}
              {state.status === "error" && (
                <div className="bg-danger-soft flex flex-wrap items-center justify-between gap-1 rounded-lg px-3 py-2">
                  <div className="text-ink flex min-w-0 items-start gap-2 text-sm">
                    <AlertIcon />
                    <span className="wrap-anywhere min-w-0">
                      <strong className="block">Chưa lưu được câu trả lời</strong>
                      {state.error}
                    </span>
                  </div>
                  <Button
                    type="button"
                    className="action-link text-ink min-h-11 px-2 text-sm"
                    onClick={() => workspace.retry(current.questionId)}
                  >
                    Thử lại
                  </Button>
                </div>
              )}
            </div>
          )}
          <div className="grid min-w-0 grid-cols-2 gap-2 sm:flex sm:justify-between">
            <Button
              type="button"
              className={`${pageAction} border-line text-ink hover:border-brand enabled:hover:bg-brand-soft`}
              disabled={index === 0}
              onClick={() => workspace.goTo(index - 1)}
            >
              <ArrowLeftIcon /> Câu trước
            </Button>
            <Button
              type="button"
              className={`${pageAction} border-brand bg-brand text-white enabled:hover:brightness-95`}
              disabled={index === items.length - 1}
              onClick={() => workspace.goTo(index + 1)}
            >
              Câu sau <ArrowRightIcon />
            </Button>
          </div>
        </footer>
      </article>
      <QuestionNavigator
        items={items}
        workspace={workspace}
        review={review}
        onReview={() => {
          workspace.saveDirty(current.questionId);
          review.setOpen(true);
        }}
      />
    </div>
  );
}
