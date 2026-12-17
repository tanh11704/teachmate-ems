import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { Button } from "@teachmate/ui";
import type { StudentAssignment } from "./api";
import { attempts, dateTime, duration } from "./format";
import { CalendarIcon, ClassIcon, PlayIcon, RepeatIcon, TimerIcon } from "./icons";

const statusDetails = {
  OPEN: {
    badge: "Đang mở",
    classes: "bg-brand-soft text-ink",
    footer: "Bài đang mở — hãy hoàn thành trước hạn chót.",
  },
  UPCOMING: {
    badge: "Sắp mở",
    classes: "bg-info/15 text-ink",
    footer: "Bài chưa mở, bạn chưa thể bắt đầu.",
  },
  COMPLETED: {
    badge: "Đã làm",
    classes: "bg-success/15 text-ink",
    footer: "Bạn đã làm bài này.",
  },
  MISSED: {
    badge: "Đã hết hạn",
    classes: "bg-app text-muted",
    footer: "Bài đã hết hạn và không thể mở lại.",
  },
} satisfies Record<StudentAssignment["status"], { badge: string; classes: string; footer: string }>;

const dayInMs = 24 * 60 * 60 * 1000;
const badgeClass = "rounded-full px-3 py-1 text-xs font-semibold";

export function AssignmentCard({
  assignment,
  onStart,
  pending,
  startDisabled,
  error,
  consentRequired,
}: {
  assignment: StudentAssignment;
  onStart?: () => void;
  pending: boolean;
  startDisabled: boolean;
  error?: string;
  consentRequired?: boolean;
}) {
  const details = statusDetails[assignment.status];
  const upcoming = assignment.status === "UPCOMING";
  const untilClose = Date.parse(assignment.closesAt) - Date.now();
  const dueSoon = assignment.status === "OPEN" && untilClose > 0 && untilClose < dayInMs;

  return (
    <article className="border-line bg-paper flex h-full min-w-0 flex-col gap-4 rounded-xl border p-5">
      <div className="flex flex-wrap items-center gap-2">
        <span className={`${badgeClass} ${details.classes}`}>
          {assignment.resumable ? "Đang làm" : details.badge}
        </span>
        {dueSoon && <span className={`${badgeClass} bg-attention/25 text-ink`}>Sắp hết hạn</span>}
      </div>
      <div className="min-w-0 space-y-2">
        <h2 className="text-ink wrap-anywhere text-lg font-semibold">{assignment.title}</h2>
        <p className="bg-app text-muted inline-flex min-w-0 max-w-full items-start gap-2 rounded-lg px-2.5 py-1.5 text-sm">
          <ClassIcon />
          <span className="wrap-anywhere min-w-0">
            {assignment.classroomName}
            {assignment.subject && ` · ${assignment.subject}`}
          </span>
        </p>
      </div>
      <dl className="border-line mt-auto grid min-w-0 grid-cols-2 gap-3 border-t pt-3 sm:grid-cols-3">
        <AssignmentFact
          className="col-span-2 sm:col-span-1"
          icon={<CalendarIcon />}
          label={upcoming ? "Mở lúc" : "Hạn chót"}
        >
          {upcoming && (
            <>
              <time dateTime={assignment.opensAt}>{dateTime(assignment.opensAt)}</time>
              <span className="text-muted mt-2 block text-xs font-medium">Hạn chót</span>
            </>
          )}
          <time dateTime={assignment.closesAt}>{dateTime(assignment.closesAt)}</time>
        </AssignmentFact>
        <AssignmentFact icon={<TimerIcon />} label="Thời lượng">
          {duration(assignment.durationSeconds)}
        </AssignmentFact>
        <AssignmentFact icon={<RepeatIcon />} label="Lượt còn lại">
          {attempts(assignment.attemptsRemaining, assignment.maxAttempts)}
        </AssignmentFact>
      </dl>
      <p className="text-muted text-sm">{details.footer}</p>
      {assignment.startable && onStart && (
        <Button
          type="button"
          disabled={startDisabled}
          aria-busy={pending}
          onClick={onStart}
          className="bg-brand text-white focus-visible:outline-ink inline-flex min-h-11 w-full cursor-pointer items-center justify-center gap-2 rounded-lg px-4 py-2 text-center text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 enabled:hover:brightness-95 enabled:active:brightness-90 disabled:cursor-not-allowed disabled:opacity-50 sm:w-auto sm:self-start"
        >
          {pending ? (
            <span
              aria-hidden="true"
              className="size-4 shrink-0 animate-spin rounded-full border-2 border-current border-r-transparent motion-reduce:animate-none"
            />
          ) : (
            <PlayIcon />
          )}
          {pending
            ? "Đang bắt đầu…"
            : assignment.resumable
              ? "Tiếp tục làm bài"
              : "Bắt đầu làm bài"}
        </Button>
      )}
      {error && (
        <div className="space-y-2">
          <p
            role="alert"
            className="border-danger bg-danger-soft wrap-anywhere rounded-lg border p-3 text-sm"
          >
            {error}
          </p>
          {consentRequired && (
            <Link className="action-link text-brand inline-block text-sm" to="/guardians">
              Đi tới Liên kết phụ huynh
            </Link>
          )}
        </div>
      )}
    </article>
  );
}

function AssignmentFact({
  className = "",
  icon,
  label,
  children,
}: {
  className?: string;
  icon: ReactNode;
  label: string;
  children: ReactNode;
}) {
  return (
    <div
      className={`grid min-w-0 grid-cols-[1.25rem_minmax(0,1fr)] content-start gap-x-2 gap-y-0.5 ${className}`}
    >
      <dt className="text-muted col-span-2 flex min-w-0 items-center gap-2 text-xs font-medium">
        {icon}
        <span className="wrap-anywhere min-w-0">{label}</span>
      </dt>
      <dd className="text-ink wrap-anywhere col-start-2 min-w-0 text-sm font-semibold">
        {children}
      </dd>
    </div>
  );
}
