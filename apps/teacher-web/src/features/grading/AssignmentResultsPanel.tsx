import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import { Button, ConfirmDialog } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useId, useMemo, useRef, useState } from "react";
import { releaseModeLabels } from "../assessments/policyLabels";
import { IconAlert, IconCalendar, IconUsers } from "../assessments/ui/icons";
import { studentName, time } from "../assignments/assignmentLabels";
import { assignmentResultsApi, type AssignmentAttemptSummary } from "./api";
import { AttemptResultDialog } from "./AttemptResultDialog";
import { QuestionFeedbackSection } from "./QuestionFeedbackSection";
import { RegradeDialog } from "./RegradeDialog";
import { badgeClass, resultAction, scoreLabel, scoringBadge } from "./resultLabels";
import { useAssignmentResults } from "./useAssignmentResults";
import { useQuestionFeedback } from "./useQuestionFeedback";
import { useRegrade } from "./useRegrade";

type PanelProps = {
  assessmentId: string;
  assignmentId: string;
  canManage: boolean;
  initiallyExpanded?: boolean;
};
const columns =
  "@min-[35rem]:grid-cols-[minmax(0,1.5fr)_minmax(0,.5fr)_minmax(0,1.2fr)_minmax(0,1fr)_minmax(0,.85fr)_minmax(0,.65fr)]";

export function AssignmentResultsPanel(props: PanelProps) {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  return (
    <ResultsPanel
      key={`${session?.user.id}:${workspaceId}:${props.assessmentId}:${props.assignmentId}`}
      {...props}
      session={session}
      workspaceId={workspaceId}
    />
  );
}

function ResultsPanel({
  assessmentId,
  assignmentId,
  canManage,
  initiallyExpanded = false,
  session,
  workspaceId,
}: PanelProps & { session?: LoginSession | null; workspaceId?: string }) {
  const api = useMemo(
    () => (session && workspaceId ? assignmentResultsApi(session, workspaceId) : null),
    [session, workspaceId],
  );
  const id = useId();
  const toggle = useRef<HTMLButtonElement>(null);
  const [expanded, setExpanded] = useState(initiallyExpanded);
  const [confirm, setConfirm] = useState(false);
  const [selected, setSelected] = useState<AssignmentAttemptSummary | null>(null);
  const [regradeTarget, setRegradeTarget] = useState<{
    questionId: string;
    position: number;
  } | null>(null);
  const [historyOpen, setHistoryOpen] = useState(false);
  const { state, reload, release, releaseState } = useAssignmentResults(
    api,
    assessmentId,
    assignmentId,
    expanded,
  );
  const feedback = useQuestionFeedback(api, assessmentId, assignmentId, expanded);
  const regrade = useRegrade(api, assessmentId, assignmentId, expanded && historyOpen, () => {
    reload();
    feedback.reload();
  });
  const count = state.kind === "ready" ? state.data.attempts.length : null;
  const busy = releaseState === "pending";
  const canRelease =
    canManage &&
    state.kind === "ready" &&
    state.data.release.mode === "MANUAL_RELEASE" &&
    !state.data.release.releasedAt;

  return (
    <div className="min-w-0">
      <button
        type="button"
        className={`${resultAction} inline-flex flex-wrap items-center justify-center gap-2 sm:w-auto`}
        ref={toggle}
        aria-expanded={expanded}
        aria-controls={id}
        onClick={() => setExpanded((open) => !open)}
      >
        <IconUsers className="size-4 shrink-0" />
        Kết quả bài làm{count === null ? "" : ` (${count})`}
      </button>
      <section
        id={id}
        aria-label="Kết quả bài làm"
        hidden={!expanded}
        className="border-line bg-app @container mt-2 min-w-0 space-y-3 rounded-xl border p-3 sm:p-4"
      >
        {state.kind === "loading" && (
          <p role="status" className="text-muted text-sm">
            Đang tải kết quả…
          </p>
        )}
        {state.kind === "forbidden" && <ResultError message="Bạn không có quyền xem kết quả." />}
        {state.kind === "notFound" && <ResultError message="Không tìm thấy lần giao bài." />}
        {state.kind === "error" && (
          <ResultError message="Không tải được kết quả bài làm. Vui lòng thử lại." retry={reload} />
        )}
        {state.kind === "ready" && (
          <>
            <div className="border-line bg-paper @min-[25rem]:grid-cols-[minmax(0,1fr)_auto] @min-[25rem]:items-center grid min-w-0 gap-3 rounded-lg border px-3 py-3">
              <div className="flex min-w-0 items-start gap-2">
                <IconCalendar className="text-brand mt-0.5 size-4 shrink-0" />
                <div className="min-w-0 space-y-1">
                  <p className="text-ink wrap-anywhere text-sm font-semibold">
                    {releaseModeLabels[state.data.release.mode]}
                  </p>
                  <p
                    className="text-muted wrap-anywhere flex min-w-0 flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs"
                    role={releaseState === "success" ? "status" : undefined}
                  >
                    {state.data.release.releasedAt ? (
                      <>
                        <span className={`${badgeClass} border-success/30 bg-success/15 text-ink`}>
                          Đã công bố
                        </span>
                        <span>
                          lúc{" "}
                          <time dateTime={state.data.release.releasedAt}>
                            {time(state.data.release.releasedAt)}
                          </time>
                        </span>
                      </>
                    ) : (
                      "Chưa công bố"
                    )}
                  </p>
                </div>
              </div>
              {canRelease && (
                <Button
                  type="button"
                  className={`${resultAction} assessment-button-primary @min-[25rem]:w-auto`}
                  disabled={busy}
                  onClick={() => setConfirm(true)}
                >
                  {busy ? "Đang công bố…" : "Công bố kết quả"}
                </Button>
              )}
            </div>
            {(releaseState === "error" || releaseState === "forbidden") && (
              <ResultError
                message={
                  releaseState === "forbidden"
                    ? "Bạn không có quyền công bố kết quả."
                    : "Không thể công bố kết quả. Vui lòng thử lại."
                }
              />
            )}
            <QuestionFeedbackSection
              state={feedback.state}
              reload={feedback.reload}
              canManage={canManage}
              dismiss={feedback.dismiss}
              dismissState={feedback.dismissState}
              resetDismissState={feedback.resetDismissState}
              onOpenRegrade={(target) => {
                regrade.reset();
                setRegradeTarget(target);
              }}
              fallbackFocusRef={toggle}
            />
            <details
              className="border-line bg-paper min-w-0 rounded-lg border"
              onToggle={(event) => setHistoryOpen(event.currentTarget.open)}
            >
              <summary className="text-ink min-h-11 cursor-pointer select-none px-3 py-2.5 text-sm font-semibold">
                Lịch sử chấm lại
              </summary>
              <div className="border-line space-y-2 border-t p-3 text-sm">
                {regrade.historyState.kind === "loading" && (
                  <p role="status" className="text-muted">
                    Đang tải lịch sử chấm lại…
                  </p>
                )}
                {regrade.historyState.kind === "forbidden" && (
                  <ResultError message="Bạn không có quyền xem lịch sử chấm lại." />
                )}
                {regrade.historyState.kind === "error" && (
                  <ResultError
                    message="Không tải được lịch sử chấm lại. Vui lòng thử lại."
                    retry={regrade.reloadHistory}
                  />
                )}
                {regrade.historyState.kind === "ready" &&
                  (regrade.historyState.data.regrades.length === 0 ? (
                    <p className="text-muted">Chưa có đợt chấm lại nào.</p>
                  ) : (
                    <ul aria-label="Lịch sử chấm lại" className="grid min-w-0 gap-2">
                      {regrade.historyState.data.regrades.map((entry) => (
                        <li
                          key={entry.receipt.regradeId}
                          className="border-line bg-app min-w-0 space-y-1 rounded-lg border p-2.5"
                        >
                          <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1">
                            <time
                              dateTime={entry.receipt.createdAt}
                              className="text-ink font-semibold tabular-nums"
                            >
                              {time(entry.receipt.createdAt)}
                            </time>
                            <span className="text-muted wrap-anywhere text-xs">
                              {studentName(entry.actorDisplayName)}
                            </span>
                            <span className={`${badgeClass} border-line bg-paper text-ink`}>
                              v{entry.receipt.fromVersion} → v{entry.receipt.toVersion}
                            </span>
                            <span
                              className={`${badgeClass} border-brand/25 bg-brand-soft text-ink`}
                            >
                              Đổi {entry.receipt.changedCount}/{entry.receipt.affectedCount} bài
                            </span>
                          </div>
                          <p className="text-ink wrap-anywhere whitespace-pre-wrap text-sm">
                            {entry.receipt.reason}
                          </p>
                        </li>
                      ))}
                    </ul>
                  ))}
              </div>
            </details>
            {state.data.attempts.length ? (
              <AttemptRows attempts={state.data.attempts} onSelect={setSelected} />
            ) : (
              <p className="text-muted flex min-w-0 items-center gap-2 px-1 py-2 text-sm">
                <IconUsers className="size-4 shrink-0" /> Chưa có học sinh nộp bài.
              </p>
            )}
          </>
        )}
      </section>
      <AnimatePresence>
        {confirm && (
          <ConfirmDialog
            key="release"
            title="Công bố kết quả?"
            description="Học sinh sẽ xem được kết quả khi đã đủ điều kiện theo chính sách của lần giao bài."
            confirmLabel="Xác nhận công bố"
            pendingLabel="Đang công bố…"
            busy={busy}
            confirmDisabled={!canRelease}
            buttonClassName="min-h-11 enabled:cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2"
            fallbackFocusRef={toggle}
            onCancel={() => setConfirm(false)}
            onConfirm={() => void release().finally(() => setConfirm(false))}
          />
        )}
        {selected && (
          <AttemptResultDialog
            key={selected.attemptId}
            api={api}
            assessmentId={assessmentId}
            assignmentId={assignmentId}
            attempt={selected}
            onClose={() => setSelected(null)}
            fallbackFocusRef={toggle}
          />
        )}
        {regradeTarget && (
          <RegradeDialog
            key={regradeTarget.questionId}
            questionId={regradeTarget.questionId}
            position={regradeTarget.position}
            previewState={regrade.previewState}
            regradeState={regrade.regradeState}
            onPreview={regrade.preview}
            onConfirm={regrade.submitRegrade}
            onClose={() => {
              regrade.reset();
              setRegradeTarget(null);
            }}
            fallbackFocusRef={toggle}
          />
        )}
      </AnimatePresence>
    </div>
  );
}

function AttemptRows({
  attempts,
  onSelect,
}: {
  attempts: AssignmentAttemptSummary[];
  onSelect: (attempt: AssignmentAttemptSummary) => void;
}) {
  return (
    <div className="min-w-0 space-y-1.5">
      <div
        aria-hidden="true"
        className={`text-muted @min-[35rem]:grid hidden min-w-0 gap-2 px-3 text-xs font-semibold ${columns}`}
      >
        <span>Học sinh</span>
        <span>Lượt</span>
        <span>Nộp lúc</span>
        <span>Trạng thái</span>
        <span>Điểm</span>
      </div>
      <ul aria-label="Bài đã nộp" className="@min-[35rem]:gap-1.5 grid min-w-0 gap-2">
        {attempts.map((attempt) => {
          const name = studentName(attempt.student.displayName);
          const status = scoringBadge(attempt.scoringStatus);
          return (
            <li
              key={attempt.attemptId}
              className={`border-line bg-paper grid min-w-0 grid-cols-[minmax(0,1fr)_minmax(0,auto)] items-center gap-x-2 gap-y-1.5 rounded-lg border p-3 text-sm ${columns}`}
            >
              <p className="text-ink wrap-anywhere @min-[35rem]:col-start-auto @min-[35rem]:row-start-auto col-start-1 row-start-1 min-w-0 font-semibold">
                {name}
              </p>
              <p className="text-muted @min-[35rem]:col-span-1 @min-[35rem]:row-start-auto @min-[35rem]:text-sm col-span-2 row-start-3 min-w-0 text-xs tabular-nums">
                <span className="@min-[35rem]:sr-only">Lượt </span>
                {attempt.attemptNumber}
              </p>
              <time
                dateTime={attempt.submittedAt}
                className="text-muted @min-[35rem]:col-start-auto @min-[35rem]:row-start-auto col-start-1 row-start-2 min-w-0 break-words text-xs tabular-nums"
              >
                {time(attempt.submittedAt)}
              </time>
              <div className="@min-[35rem]:col-start-auto @min-[35rem]:row-start-auto @min-[35rem]:justify-self-start col-start-2 row-start-1 min-w-0 justify-self-end">
                <span className={`${badgeClass} ${status.classes}`}>{status.label}</span>
              </div>
              <p
                className={`@min-[35rem]:col-start-auto @min-[35rem]:row-start-auto @min-[35rem]:text-left col-start-2 row-start-2 min-w-0 break-words text-right tabular-nums ${attempt.scoringStatus === "GRADED" ? "text-ink font-semibold" : "text-muted"}`}
              >
                {scoreLabel(attempt)}
              </p>
              <Button
                type="button"
                className={`${resultAction} @min-[35rem]:col-span-1 col-span-full`}
                aria-label={`Xem chi tiết bài làm của ${name}, lượt ${attempt.attemptNumber}`}
                onClick={() => onSelect(attempt)}
              >
                <span aria-hidden="true" className="@min-[35rem]:hidden">
                  Xem chi tiết
                </span>
                <span aria-hidden="true" className="@min-[35rem]:inline hidden">
                  Xem
                </span>
              </Button>
            </li>
          );
        })}
      </ul>
    </div>
  );
}

function ResultError({ message, retry }: { message: string; retry?: () => void }) {
  return (
    <div role="alert" className="blueprint-callout blueprint-callout-danger">
      <IconAlert className="size-4 shrink-0" />
      <span className="wrap-anywhere min-w-0 flex-1 basis-32">{message}</span>
      {retry && (
        <Button type="button" className={`${resultAction} sm:w-auto`} onClick={retry}>
          Thử lại
        </Button>
      )}
    </div>
  );
}
