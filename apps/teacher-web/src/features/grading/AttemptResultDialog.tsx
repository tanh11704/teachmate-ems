import { Button, Dialog } from "@teachmate/ui";
import type { RefObject } from "react";
import { IconAlert } from "../assessments/ui/icons";
import { studentName, time } from "../assignments/assignmentLabels";
import type { AssignmentAttemptSummary, AssignmentResultsApi, GraderItemResult } from "./api";
import {
  answerLabel,
  badgeClass,
  outcome,
  points,
  resultAction,
  scoreLabel,
  scoringBadge,
} from "./resultLabels";
import { useAssignmentAttemptResult } from "./useAssignmentResults";

export function AttemptResultDialog({
  api,
  assessmentId,
  assignmentId,
  attempt,
  onClose,
  fallbackFocusRef,
}: {
  api: AssignmentResultsApi | null;
  assessmentId: string;
  assignmentId: string;
  attempt: AssignmentAttemptSummary;
  onClose: () => void;
  fallbackFocusRef: RefObject<HTMLButtonElement | null>;
}) {
  const { state, reload } = useAssignmentAttemptResult(
    api,
    assessmentId,
    assignmentId,
    attempt.attemptId,
  );
  const summary = state.kind === "ready" ? state.data : attempt;
  const status = scoringBadge(summary.scoringStatus);
  return (
    <Dialog title="Chi tiết bài làm" onClose={onClose} fallbackFocusRef={fallbackFocusRef}>
      <div className="border-line bg-app mb-4 grid min-w-0 gap-2 rounded-lg border p-3">
        <p className="text-ink wrap-anywhere font-semibold">
          {studentName(summary.student.displayName)}
        </p>
        <div className="text-muted flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1 text-sm">
          <span>Lượt {summary.attemptNumber}</span>
          <time dateTime={summary.submittedAt}>{time(summary.submittedAt)}</time>
          <span className={`${badgeClass} ${status.classes}`}>{status.label}</span>
        </div>
        {summary.scoringStatus && (
          <p className="text-ink font-semibold tabular-nums">
            {summary.scoringStatus === "GRADED"
              ? `Điểm ${scoreLabel(summary)}`
              : scoreLabel(summary)}
          </p>
        )}
      </div>

      {state.kind === "loading" && (
        <p role="status" className="text-muted text-sm">
          Đang tải chi tiết…
        </p>
      )}
      {state.kind === "ready" &&
        (state.data.items.length ? (
          <ol className="grid min-w-0 gap-3">
            {state.data.items.map((item) => (
              <GraderItem key={item.questionId} item={item} />
            ))}
          </ol>
        ) : (
          <p className="text-muted text-sm">Bài nộp này chưa có dữ liệu chấm điểm.</p>
        ))}
      {state.kind !== "loading" && state.kind !== "ready" && (
        <div className="blueprint-callout blueprint-callout-danger">
          <IconAlert className="size-4 shrink-0" />
          <p role="alert" className="wrap-anywhere min-w-0 flex-1 basis-32">
            {state.kind === "forbidden"
              ? "Bạn không có quyền xem chi tiết bài làm."
              : state.kind === "notFound"
                ? "Không tìm thấy bài làm."
                : "Không tải được chi tiết bài làm. Vui lòng thử lại."}
          </p>
          {state.kind === "error" && (
            <Button type="button" className={`${resultAction} sm:w-auto`} onClick={reload}>
              Thử lại
            </Button>
          )}
        </div>
      )}
    </Dialog>
  );
}

function GraderItem({ item }: { item: GraderItemResult }) {
  const { label, classes } = outcome[item.outcome];
  return (
    <li className="border-line grid min-w-0 gap-2 rounded-lg border p-3">
      <div className="flex min-w-0 flex-wrap items-center gap-2">
        <h3 className="text-ink mr-auto font-bold">Câu {item.position}</h3>
        {item.keyVersion !== undefined && item.keyVersion > item.questionVersion && (
          <span className={`${badgeClass} border-brand/25 bg-brand-soft text-ink`}>
            Đáp án v{item.keyVersion}
          </span>
        )}
        <span className={`${badgeClass} ${classes}`}>{label}</span>
        <span className="text-muted text-sm tabular-nums">
          {item.score === null ? "—" : points(item.score)} / {points(item.maxScore)} điểm
        </span>
      </div>
      <dl className="grid min-w-0 gap-2 text-sm">
        <ResultFact label="Câu trả lời của học sinh" value={answerLabel(item.rawAnswer)} />
        {item.normalizedAnswer !== null && (
          <ResultFact label="Bản chuẩn hóa" value={item.normalizedAnswer} />
        )}
        {item.correctAnswer && (
          <ResultFact label="Đáp án đúng" value={answerLabel(item.correctAnswer)} />
        )}
        {item.gradingGuide && <ResultFact label="Hướng dẫn chấm" value={item.gradingGuide} />}
      </dl>
    </li>
  );
}

function ResultFact({ label, value }: { label: string; value: string }) {
  return (
    <div className="grid min-w-0 gap-x-3 gap-y-0.5 sm:grid-cols-[10rem_minmax(0,1fr)]">
      <dt className="text-muted">{label}</dt>
      <dd className="text-ink wrap-anywhere min-w-0 whitespace-pre-wrap font-medium">{value}</dd>
    </div>
  );
}
