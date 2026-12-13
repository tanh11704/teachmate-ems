import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { Button } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useState, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import { attemptMembership } from "../exam-session/membership";
import type { FeedbackReleaseMode, StudentAttemptResult, StudentItemResult } from "./api";
import { resultAssets } from "./assets";
import { AlertIcon, ArrowLeftIcon, CheckIcon, ClockIcon, TrophyIcon } from "./icons";
import { formatPoints } from "./format";
import { QuestionFeedbackDialog } from "./QuestionFeedbackDialog";
import { ResultItemList } from "./ResultItemList";
import { useAttemptResult } from "./useAttemptResult";
import { useQuestionFeedback } from "./useQuestionFeedback";

const typeLabels = {
  QUIZ: "Kiểm tra nhanh",
  HOMEWORK: "Bài tập",
  DIAGNOSTIC: "Kiểm tra chẩn đoán",
  MOCK: "Thi thử",
  DRILL: "Luyện tập theo giờ",
} satisfies Record<StudentAttemptResult["assessmentType"], string>;

const releaseMessages = {
  AFTER_WINDOW_CLOSE: "Kết quả hiển thị sau khi đề đóng và bài đã được chấm xong.",
  AFTER_FINAL_SUBMISSION: "Kết quả hiển thị sau khi bài nộp cuối được chấm xong.",
  MANUAL_RELEASE: "Kết quả hiển thị sau khi đề đóng, bài đã được chấm xong và giáo viên công bố.",
} satisfies Record<FeedbackReleaseMode, string>;

const action =
  "border-line bg-paper text-ink hover:border-brand hover:bg-brand-soft active:brightness-95 focus-visible:outline-ink inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg border px-4 py-2 text-center text-sm font-semibold sm:w-auto";
const receiptTime = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  hour: "2-digit",
  minute: "2-digit",
});
const receiptDate = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
});

export function AttemptResultPage() {
  const { attemptId } = useParams();
  const session = useAuthSession()?.session;
  const membership = session && attemptMembership(session);
  return (
    <section className="w-full min-w-0 max-w-5xl space-y-4 self-start" aria-label="Kết quả bài làm">
      <Link
        to="/assessments"
        className="action-link text-ink inline-flex min-h-11 max-w-full items-center gap-2 px-1 text-sm"
      >
        <ArrowLeftIcon /> Quay lại danh sách bài
      </Link>
      {!session || !membership ? (
        <ResultProblem message="Bạn không có quyền xem kết quả bài làm này." />
      ) : !attemptId ? (
        <ResultProblem message="Không tìm thấy kết quả bài làm." />
      ) : (
        <ResultContent session={session} tenantId={membership.workspaceId} attemptId={attemptId} />
      )}
    </section>
  );
}

function ResultContent({
  session,
  tenantId,
  attemptId,
}: {
  session: LoginSession;
  tenantId: string;
  attemptId: string;
}) {
  const { state, retry } = useAttemptResult(session, tenantId, attemptId);
  switch (state.kind) {
    case "loading":
      return (
        <div
          role="status"
          className="border-line bg-paper min-w-0 space-y-4 rounded-xl border p-5 motion-safe:animate-pulse"
        >
          <span className="sr-only">Đang tải kết quả…</span>
          <div aria-hidden="true" className="bg-brand-soft h-5 w-24 rounded-full" />
          <div aria-hidden="true" className="bg-app h-8 w-3/4 rounded" />
          <div aria-hidden="true" className="bg-app h-16 rounded" />
        </div>
      );
    case "notFound":
      return <ResultProblem message="Không tìm thấy kết quả bài làm." />;
    case "forbidden":
      return <ResultProblem message="Bạn không có quyền xem kết quả bài làm này." />;
    case "notSubmitted":
      return (
        <ResultProblem message="Bài làm chưa được nộp.">
          <Link className={action} to={`/attempts/${encodeURIComponent(attemptId)}`}>
            Quay lại bài làm
          </Link>
        </ResultProblem>
      );
    case "error":
      return (
        <ResultProblem message="Không thể tải kết quả. Vui lòng thử lại.">
          <Button type="button" className={action} onClick={retry}>
            Thử lại
          </Button>
        </ResultProblem>
      );
    case "ready":
      return <ResultView session={session} tenantId={tenantId} result={state.result} />;
  }
}

function ResultView({
  session,
  tenantId,
  result,
}: {
  session: LoginSession;
  tenantId: string;
  result: StudentAttemptResult;
}) {
  const { score, feedback, submittedAt } = result;
  const published = feedback.available && result.scoringStatus === "GRADED";
  const pending =
    result.scoringStatus === "PENDING_MANUAL_REVIEW" ||
    feedback.lockedReason === "PENDING_MANUAL_REVIEW";
  const date = new Date(submittedAt);
  const detailLevel = feedback.detailLevel;
  const canReport =
    published && (detailLevel === "SCORE_AND_CORRECTNESS" || detailLevel === "FULL_EXPLANATION");
  const { feedbackByQuestion, submitState, submit, resetSubmitState } = useQuestionFeedback(
    session,
    tenantId,
    result.attemptId,
    canReport,
  );
  const [reportingItem, setReportingItem] = useState<StudentItemResult | null>(null);

  return (
    <div className="grid min-w-0 gap-4">
      <header className="border-line bg-paper grid min-w-0 grid-cols-[minmax(0,1fr)_5rem] items-center gap-3 rounded-2xl border p-4 sm:grid-cols-[minmax(0,1fr)_9rem] sm:gap-5 sm:p-6 lg:grid-cols-[minmax(0,1fr)_12rem]">
        <div className="min-w-0 space-y-2">
          <p className="text-muted text-sm font-semibold">Kết quả bài làm</p>
          <h1 className="text-ink wrap-anywhere text-2xl font-bold sm:text-3xl">{result.title}</h1>
          <div className="flex min-w-0 flex-wrap items-center gap-2 text-sm">
            <span className="bg-brand-soft text-ink rounded-full px-2.5 py-1 font-semibold">
              {typeLabels[result.assessmentType]}
            </span>
            <span className="text-muted font-medium">Lượt {result.attemptNumber}</span>
            {published && result.regradedAt && (
              <span className="border-attention/45 bg-attention/20 text-ink inline-flex items-center gap-1 rounded-full border px-2.5 py-1 text-xs font-semibold">
                <ClockIcon className="size-3.5 shrink-0" />
                <span>
                  Điểm đã được cập nhật{" "}
                  <time dateTime={result.regradedAt}>
                    {receiptTime.format(new Date(result.regradedAt))}{" "}
                    {receiptDate.format(new Date(result.regradedAt))}
                  </time>
                </span>
              </span>
            )}
          </div>
        </div>
        <ResultIllustration key={String(published)} published={published} />
      </header>

      <section
        aria-label="Biên nhận nộp bài"
        className="border-brand/40 bg-paper flex min-w-0 items-start gap-3 rounded-xl border p-4"
      >
        <span className="bg-brand-soft text-ink grid size-9 shrink-0 place-items-center rounded-full">
          <CheckIcon />
        </span>
        <p className="text-ink wrap-anywhere self-center text-sm font-semibold">
          Đã nộp lúc{" "}
          <time dateTime={submittedAt}>
            {receiptTime.format(date)} {receiptDate.format(date)}
          </time>
        </p>
      </section>

      {published && score ? (
        <>
          <section
            aria-label="Tổng điểm"
            className="border-brand/30 bg-brand-soft flex min-w-0 flex-wrap items-center gap-4 rounded-xl border p-5 sm:p-6"
          >
            <span className="bg-paper text-ink grid size-12 shrink-0 place-items-center rounded-xl">
              <TrophyIcon />
            </span>
            <div className="min-w-0 space-y-0.5">
              <h2 className="text-ink text-sm font-bold">Tổng điểm</h2>
              <p className="text-ink flex min-w-0 flex-wrap items-baseline gap-x-2 font-bold tabular-nums">
                <span className="text-4xl">{formatPoints(score.total)}</span>
                <span className="text-muted text-xl">/ {formatPoints(score.max)}</span>
              </p>
            </div>
          </section>
          {canReport && (
            <ResultItemList
              items={result.items ?? []}
              showCorrectAnswer={detailLevel === "FULL_EXPLANATION"}
              feedbackByQuestion={feedbackByQuestion}
              onReport={(item) => {
                resetSubmitState();
                setReportingItem(item);
              }}
            />
          )}
        </>
      ) : (
        <section
          aria-label="Trạng thái kết quả"
          className={`bg-paper flex min-w-0 items-start gap-3 rounded-xl border p-4 sm:p-5 ${pending ? "border-attention/70" : "border-line"}`}
        >
          <span
            className={`text-ink grid size-10 shrink-0 place-items-center rounded-xl ${pending ? "bg-attention/25" : "bg-app"}`}
          >
            <ClockIcon />
          </span>
          <div className="min-w-0 space-y-2">
            <h2
              className={`text-ink inline-block max-w-full rounded-full px-2.5 py-1 text-xs font-bold ${pending ? "bg-attention/25" : "bg-app"}`}
            >
              {pending ? "Đang chờ giáo viên chấm" : "Chưa công bố kết quả"}
            </h2>
            <p className="text-muted wrap-anywhere text-sm leading-relaxed">
              {pending
                ? "Một số câu cần giáo viên chấm tay. Điểm cuối cùng sẽ hiển thị khi bài đã chấm xong và đủ điều kiện công bố."
                : result.scoringStatus === null
                  ? "Bài nộp này chưa có dữ liệu chấm điểm."
                  : releaseMessages[feedback.releaseMode]}
            </p>
          </div>
        </section>
      )}
      <AnimatePresence>
        {reportingItem && (
          <QuestionFeedbackDialog
            key={reportingItem.questionId}
            item={reportingItem}
            submitState={submitState}
            onSubmit={submit}
            onClose={() => {
              resetSubmitState();
              setReportingItem(null);
            }}
          />
        )}
      </AnimatePresence>
    </div>
  );
}

function ResultIllustration({ published }: { published: boolean }) {
  const [failed, setFailed] = useState(false);
  const image = published ? resultAssets.released : resultAssets.pending;
  return (
    <div
      aria-hidden="true"
      className="from-brand-soft to-paper text-ink bg-linear-to-br relative grid aspect-[3/2] w-full place-items-center overflow-hidden rounded-xl"
    >
      {failed ? (
        published ? (
          <TrophyIcon />
        ) : (
          <ClockIcon />
        )
      ) : (
        <img
          src={image.src}
          alt={image.alt}
          width={image.width}
          height={image.height}
          loading="lazy"
          onError={() => setFailed(true)}
          className="absolute inset-0 h-full w-full object-cover"
        />
      )}
    </div>
  );
}

function ResultProblem({ message, children }: { message: string; children?: ReactNode }) {
  return (
    <div className="border-danger bg-danger-soft min-w-0 space-y-3 rounded-xl border p-5">
      <p role="alert" className="flex min-w-0 items-start gap-2">
        <AlertIcon /> <span className="wrap-anywhere">{message}</span>
      </p>
      {children}
    </div>
  );
}
