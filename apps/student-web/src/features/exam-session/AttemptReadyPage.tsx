import { useEffect, useRef, useState, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { Button } from "@teachmate/ui";
import { dateTime } from "../assigned-assessments/format";
import { CalendarIcon, ClipboardIcon, RepeatIcon, TimerIcon } from "../assigned-assessments/icons";
import type { examSessionApi, StudentAttempt } from "./api";
import { attemptReadyAssets } from "./assets";
import { AttemptSubmitPanel } from "./AttemptSubmitPanel";
import { ExamWorkspace } from "./ExamWorkspace";
import { CheckIcon } from "./icons";
import { attemptMembership } from "./membership";
import { useAnswerDrafts } from "./useAnswerDrafts";
import { useAttempt } from "./useAttempt";
import { useAttemptCountdown } from "./useAttemptCountdown";
import { useAttemptReview } from "./useAttemptReview";
import { useAttemptSubmission } from "./useAttemptSubmission";

const sectionClass = "w-full min-w-0 max-w-5xl space-y-5 self-start";
const secondaryAction =
  "border-line bg-paper text-ink hover:border-brand hover:bg-brand-soft active:brightness-95 focus-visible:outline-ink inline-flex min-h-11 w-full cursor-pointer items-center justify-center rounded-lg border px-4 py-2 text-center text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 sm:w-auto";
const receiptTime = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  dateStyle: "medium",
  timeStyle: "medium",
});

export function AttemptReadyPage() {
  const { attemptId } = useParams();
  const session = useAuthSession()?.session;
  const membership = session && attemptMembership(session);

  if (!session || !membership) {
    return (
      <section className={sectionClass} aria-label="Bài làm">
        <AttemptProblem message="Bạn không có quyền làm bài này." />
        <BackLink />
      </section>
    );
  }
  if (!attemptId) {
    return (
      <section className={sectionClass} aria-label="Bài làm">
        <AttemptProblem message="Không tìm thấy bài làm." />
        <BackLink />
      </section>
    );
  }
  return (
    <AttemptReadyContent
      key={`${session.user.id}:${membership.workspaceId}:${attemptId}`}
      session={session}
      tenantId={membership.workspaceId}
      attemptId={attemptId}
    />
  );
}

function AttemptReadyContent({
  session,
  tenantId,
  attemptId,
}: {
  session: LoginSession;
  tenantId: string;
  attemptId: string;
}) {
  const { api, result, retry } = useAttempt(session, tenantId, attemptId);
  return (
    <section className={sectionClass} aria-label="Bài làm">
      {result.kind === "loading" && <LoadingAttempt />}
      {result.kind === "ready" && (
        <AttemptSnapshot
          attempt={result.attempt}
          api={api}
          session={session}
          tenantId={tenantId}
          monotonicDeadline={result.monotonicDeadline}
          reconnectedAttempt={result.reconnectedAttempt}
          reload={retry}
        />
      )}
      {result.kind === "notFound" && <AttemptProblem message="Không tìm thấy bài làm." />}
      {result.kind === "denied" && <AttemptProblem message="Bạn không có quyền làm bài này." />}
      {result.kind === "consentRequired" && (
        <GuardianConsentRequiredCard message={result.message} />
      )}
      {result.kind === "error" && (
        <AttemptProblem message="Không thể tải bài làm. Vui lòng thử lại." retry={retry} />
      )}
      <BackLink />
    </section>
  );
}

function AttemptSnapshot({
  attempt,
  api,
  session,
  tenantId,
  monotonicDeadline,
  reconnectedAttempt,
  reload,
}: {
  attempt: StudentAttempt;
  api: ReturnType<typeof examSessionApi>;
  session: LoginSession;
  tenantId: string;
  monotonicDeadline: number;
  reconnectedAttempt?: StudentAttempt;
  reload: () => void;
}) {
  const seconds = useAttemptCountdown(monotonicDeadline);
  const workspace = useAnswerDrafts(attempt, api, seconds === 0, reconnectedAttempt);
  const review = useAttemptReview(attempt, api, workspace.locked, workspace.lock);
  const submission = useAttemptSubmission(attempt.attemptId, api, workspace.lock);
  const [confirmSubmit, setConfirmSubmit] = useState(false);
  const serverStatus = reconnectedAttempt?.status ?? attempt.status;
  const submitted = submission.state.kind === "confirmed" || serverStatus === "SUBMITTED";
  const submittedAt =
    submission.state.kind === "confirmed"
      ? submission.state.receipt.submittedAt
      : (reconnectedAttempt?.submittedAt ?? attempt.submittedAt);
  const frozen = submission.state.kind === "pending" || submission.state.kind === "uncertain";
  const progress = `${workspace.answered}/${workspace.total} câu đã trả lời`;
  const remaining = workspace.locked ? 0 : seconds;
  const countdown = [
    Math.floor(remaining / 3600),
    Math.floor((remaining % 3600) / 60),
    remaining % 60,
  ]
    .map((unit) => String(unit).padStart(2, "0"))
    .join(":");

  return (
    <>
      <header className="border-line bg-paper grid min-w-0 grid-cols-[minmax(0,1fr)_4.5rem] items-center gap-3 rounded-2xl border p-4 sm:grid-cols-[minmax(0,1fr)_9rem] sm:gap-5 sm:p-5">
        <div className="min-w-0 space-y-2">
          <span className="text-ink inline-flex items-center gap-2 text-sm font-semibold">
            <ClipboardIcon /> Bài làm
          </span>
          <h1 className="wrap-anywhere text-2xl font-bold sm:text-3xl">{attempt.title}</h1>
          <div className="flex flex-wrap items-center gap-2">
            {!submitted && (
              <div className="border-line bg-app flex flex-wrap items-center gap-x-2 gap-y-1 rounded-lg border px-3 py-2 text-sm">
                <TimerIcon />
                <span>Thời gian còn lại</span>
                <span
                  aria-label="Thời gian còn lại"
                  className="font-semibold tabular-nums"
                  role="timer"
                >
                  {countdown}
                </span>
              </div>
            )}
            <span
              className={`inline-flex rounded-full px-3 py-1 text-xs font-semibold ${!submitted && workspace.locked ? "bg-danger-soft text-danger" : "bg-brand-soft text-ink"}`}
              role="status"
            >
              {submitted
                ? "Đã nộp"
                : workspace.locked
                  ? seconds === 0
                    ? "Đã hết giờ"
                    : "Đã khóa"
                  : "Đang làm"}
            </span>
            {!submitted && workspace.locked && (
              <span className="text-muted text-xs font-medium tabular-nums">{progress}</span>
            )}
          </div>
        </div>
        <AttemptIllustration />
      </header>
      {submitted ? (
        <SubmissionReceipt attemptId={attempt.attemptId} submittedAt={submittedAt} />
      ) : (
        <>
          <dl className="border-line bg-paper grid min-w-0 grid-cols-2 gap-3 rounded-xl border p-4 sm:grid-cols-4">
            <AttemptFact icon={<CalendarIcon />} label="Hạn nộp">
              <time dateTime={attempt.deadline}>{dateTime(attempt.deadline)}</time>
            </AttemptFact>
            <AttemptFact icon={<TimerIcon />} label="Bắt đầu lúc">
              <time dateTime={attempt.startedAt}>{dateTime(attempt.startedAt)}</time>
            </AttemptFact>
            <AttemptFact icon={<ClipboardIcon />} label="Số câu">
              {attempt.items.length}
            </AttemptFact>
            <AttemptFact icon={<RepeatIcon />} label="Lượt">
              {attempt.attemptNumber}/{attempt.maxAttempts}
            </AttemptFact>
          </dl>
          <AttemptSubmitPanel
            submission={submission}
            confirm={confirmSubmit}
            setConfirm={setConfirmSubmit}
            locked={workspace.locked}
            progress={progress}
            prepare={workspace.prepareSubmission}
            reload={reload}
          />
          <div inert={frozen} className="min-w-0">
            <ExamWorkspace
              attempt={attempt}
              session={session}
              tenantId={tenantId}
              workspace={workspace}
              review={review}
              submissionOpen={confirmSubmit || frozen}
            />
          </div>
        </>
      )}
    </>
  );
}

function SubmissionReceipt({
  attemptId,
  submittedAt,
}: {
  attemptId: string;
  submittedAt?: string;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => heading.current?.focus(), []);

  return (
    <section className="border-brand bg-paper grid min-w-0 grid-cols-[auto_minmax(0,1fr)] items-start gap-3 rounded-xl border p-4 sm:grid-cols-[auto_minmax(0,1fr)_auto] sm:items-center sm:p-5">
      <span className="bg-brand-soft text-ink grid size-10 shrink-0 place-items-center rounded-full">
        <CheckIcon />
      </span>
      <div className="min-w-0 space-y-1">
        <h2 ref={heading} tabIndex={-1} className="text-ink text-lg font-bold outline-none">
          Biên nhận nộp bài
        </h2>
        {submittedAt && (
          <p className="text-muted wrap-anywhere text-sm">
            Đã ghi nhận lúc{" "}
            <time dateTime={submittedAt}>{receiptTime.format(new Date(submittedAt))}</time>
          </p>
        )}
      </div>
      <Link
        to={`/attempts/${encodeURIComponent(attemptId)}/result`}
        className="tm-button bg-brand focus-visible:outline-ink col-span-full inline-flex min-h-11 w-full items-center justify-center rounded-lg px-4 py-2 text-center text-sm font-bold text-white hover:brightness-95 active:brightness-90 sm:col-span-1 sm:w-auto"
      >
        Xem kết quả
      </Link>
    </section>
  );
}

function AttemptFact({
  icon,
  label,
  children,
}: {
  icon: ReactNode;
  label: string;
  children: ReactNode;
}) {
  return (
    <div className="min-w-0 space-y-1">
      <dt className="text-muted flex items-center gap-2 text-sm">
        {icon} <span className="wrap-anywhere">{label}</span>
      </dt>
      <dd className="text-ink wrap-anywhere font-semibold">{children}</dd>
    </div>
  );
}

function BackLink() {
  return (
    <Link className={secondaryAction} to="/assessments">
      Quay lại danh sách bài
    </Link>
  );
}

function GuardianConsentRequiredCard({ message }: { message: string }) {
  return (
    <div
      role="alert"
      className="border-attention bg-paper min-w-0 space-y-4 rounded-2xl border p-5 sm:p-6"
    >
      <div className="flex items-start gap-3">
        <span className="bg-brand-soft text-ink grid size-10 shrink-0 place-items-center rounded-xl">
          <svg
            aria-hidden="true"
            viewBox="0 0 24 24"
            className="size-5 shrink-0"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.75"
            strokeLinecap="round"
            strokeLinejoin="round"
          >
            <path d="M12 3 4 6.5v5.5c0 4.6 3.4 8.2 8 9.5 4.6-1.3 8-4.9 8-9.5V6.5L12 3Z" />
            <path d="M12 8v4m0 3.5h.01" />
          </svg>
        </span>
        <div className="min-w-0 space-y-1.5">
          <h1 className="text-ink text-xl font-bold">Cần người giám hộ xác nhận</h1>
          <p className="text-muted text-sm leading-relaxed">
            {message ||
              "Cần người giám hộ xác nhận đồng ý xử lý dữ liệu trước khi tiếp tục làm bài."}
          </p>
        </div>
      </div>
      <Link
        className="bg-brand focus-visible:outline-ink inline-flex min-h-11 w-full items-center justify-center rounded-lg px-4 py-2 text-center text-sm font-semibold text-white focus-visible:outline-2 focus-visible:outline-offset-2 enabled:hover:brightness-95 sm:w-auto"
        to="/guardians"
      >
        Đi tới Liên kết phụ huynh
      </Link>
    </div>
  );
}

function AttemptProblem({ message, retry }: { message: string; retry?: () => void }) {
  return (
    <div className="border-danger bg-danger-soft min-w-0 space-y-3 rounded-xl border p-5">
      <p role="alert">{message}</p>
      {retry && (
        <Button type="button" className={secondaryAction} onClick={retry}>
          Thử lại
        </Button>
      )}
    </div>
  );
}

function LoadingAttempt() {
  return (
    <div
      role="status"
      className="border-line bg-paper min-w-0 space-y-4 rounded-xl border p-5 motion-safe:animate-pulse"
    >
      <span className="sr-only">Đang tải bài làm…</span>
      <div aria-hidden="true" className="bg-brand-soft h-5 w-24 rounded-full" />
      <div aria-hidden="true" className="bg-app h-8 w-3/4 rounded" />
      <div aria-hidden="true" className="bg-app h-16 rounded" />
    </div>
  );
}

function AttemptIllustration() {
  const [imageState, setImageState] = useState<"loading" | "loaded" | "failed">("loading");
  return (
    <div
      aria-hidden="true"
      className="bg-brand-soft text-brand relative aspect-[3/2] w-full max-w-32 overflow-hidden rounded-xl sm:max-w-40"
    >
      {imageState !== "loaded" && (
        <svg className="h-full w-full" viewBox="0 0 120 80" fill="none">
          <ellipse cx="61" cy="40" rx="39" ry="31" fill="currentColor" opacity=".09" />
          <rect
            x="33"
            y="14"
            width="43"
            height="53"
            rx="6"
            fill="var(--paper)"
            stroke="currentColor"
            strokeWidth="2"
          />
          <path
            d="M42 26h21m-21 9h15m-15 9h12m-12 9h12"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
          />
          <path
            d="M74 36c5 4 10 5 16 6v10c0 10-7 16-16 20-9-4-16-10-16-20V42c6-1 11-2 16-6Z"
            fill="var(--brand-soft)"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinejoin="round"
          />
          <rect
            x="68"
            y="50"
            width="12"
            height="11"
            rx="2.5"
            fill="var(--paper)"
            stroke="currentColor"
            strokeWidth="2"
          />
          <path
            d="M71 50v-3a3 3 0 0 1 6 0v3m-3 5v2"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
          />
          <path
            d="M90 15v10m-5-5h10M20 51v8m-4-4h8"
            stroke="currentColor"
            strokeLinecap="round"
            opacity=".4"
          />
        </svg>
      )}
      {imageState !== "failed" && (
        <img
          {...attemptReadyAssets.hero}
          className={`absolute inset-0 h-full w-full object-cover ${imageState === "loading" ? "opacity-0" : ""}`}
          onLoad={() => setImageState("loaded")}
          onError={() => setImageState("failed")}
        />
      )}
    </div>
  );
}
