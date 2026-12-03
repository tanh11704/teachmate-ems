import type { ReactNode } from "react";
import type { StudentAssignment } from "./api";
import { attempts, dateTime, duration } from "./format";
import { CalendarIcon, ClassIcon, RepeatIcon, TimerIcon } from "./icons";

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

export function AssignmentCard({ assignment }: { assignment: StudentAssignment }) {
  const details = statusDetails[assignment.status];
  const upcoming = assignment.status === "UPCOMING";
  const untilClose = Date.parse(assignment.closesAt) - Date.now();
  const dueSoon = assignment.status === "OPEN" && untilClose > 0 && untilClose < dayInMs;

  return (
    <article className="border-line bg-paper flex h-full min-w-0 flex-col gap-4 rounded-xl border p-5">
      <div className="flex flex-wrap items-center gap-2">
        <span className={`${badgeClass} ${details.classes}`}>{details.badge}</span>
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
