import { useState } from "react";
import type { Classroom } from "../classrooms/api";
import { IconAlert, IconCalendar, IconLayers, IconUsers } from "../assessments/ui/icons";
import { AssignmentResultsPanel } from "../grading/AssignmentResultsPanel";
import type { AssessmentAssignment } from "./api";
import { assignmentImages, type AssignmentImage } from "./assets";
import { supplementaryBadge, targetBadge, time } from "./assignmentLabels";
import { DiagnosticScopePanel } from "./DiagnosticScopePanel";

export function AssignmentList({
  assignments,
  classrooms,
  canManage,
  canReleaseFeedback,
  initialScopeAssignmentId,
  initialResultsAssignmentId,
  onSupplement,
}: {
  assignments: AssessmentAssignment[];
  classrooms: Classroom[];
  canManage: boolean;
  canReleaseFeedback: boolean;
  initialScopeAssignmentId?: string;
  initialResultsAssignmentId?: string;
  onSupplement: (assignment: AssessmentAssignment) => void;
}) {
  if (assignments.length === 0)
    return (
      <div className="blueprint-empty">
        <Illustration image={assignmentImages.emptyAssignments} />
        <p className="font-semibold">Chưa giao bài cho lớp nào.</p>
        <p className="text-muted text-sm">Bài đã giao sẽ hiện ở đây kèm số học sinh nhận.</p>
      </div>
    );
  const className = (id: string) =>
    classrooms.find((c) => c.id === id)?.name ?? "Lớp không còn hiển thị";
  return (
    <ul className="grid min-w-0 gap-3" aria-label="Bài đã giao">
      {assignments.map((assignment) => {
        const badge = targetBadge(assignment);
        const lateJoiners = assignment.lateJoinerEnrollmentIds ?? [];
        return (
          <li
            key={assignment.id}
            className="border-line bg-paper grid min-w-0 gap-2 rounded-lg border p-3 sm:p-4"
          >
            <div className="flex min-w-0 flex-wrap items-center gap-2">
              <h3 className="mr-auto min-w-0 break-words font-semibold">
                {className(assignment.classroomId)}
              </h3>
              <span
                className={`max-w-full break-words rounded-full border px-2.5 py-0.5 text-xs font-semibold ${badge.className}`}
              >
                {badge.label}
              </span>
              {assignment.kind === "SUPPLEMENTARY" && (
                <span
                  className={`rounded-full border px-2.5 py-0.5 text-xs font-semibold ${supplementaryBadge.className}`}
                >
                  {supplementaryBadge.label}
                </span>
              )}
            </div>
            <p className="text-muted flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1 text-sm">
              <span className="text-ink inline-flex items-center gap-1 font-semibold">
                <IconUsers className="size-4" />
                {assignment.recipientCount} học sinh
              </span>
              <span className="inline-flex min-w-0 flex-wrap items-center gap-1">
                <IconCalendar className="size-4" />
                <span className="whitespace-nowrap">{time(assignment.opensAt)}</span>
                <span aria-hidden="true">→</span>
                <span className="sr-only">đến</span>
                <span className="whitespace-nowrap">{time(assignment.closesAt)}</span>
              </span>
            </p>
            <AssignmentResultsPanel
              assessmentId={assignment.assessmentId}
              assignmentId={assignment.id}
              canManage={canReleaseFeedback}
              initiallyExpanded={assignment.id === initialResultsAssignmentId}
            />
            {assignment.kind === "SUPPLEMENTARY" && (
              <>
                <p className="text-muted inline-flex min-w-0 items-start gap-1 text-sm">
                  <IconLayers className="mt-0.5 size-4 shrink-0" />
                  <span className="min-w-0 break-words">
                    {assignment.conceptIds.length} concept đã xác nhận
                  </span>
                </p>
                <DiagnosticScopePanel
                  assessmentId={assignment.assessmentId}
                  assignmentId={assignment.id}
                  initiallyExpanded={assignment.id === initialScopeAssignmentId}
                />
              </>
            )}
            <p className="text-muted text-xs">Giao lúc {time(assignment.assignedAt)}</p>
            {assignment.targetType === "CLASSROOM" && lateJoiners.length > 0 && (
              <div className="blueprint-callout blueprint-callout-warning">
                <IconAlert />
                <span className="min-w-0 flex-1 basis-40 break-words">
                  {lateJoiners.length} học sinh vào lớp sau khi giao — chưa nhận bài này.
                </span>
                {canManage && (
                  <button
                    type="button"
                    className="assessment-button cursor-pointer px-3 py-1.5 text-sm"
                    onClick={() => onSupplement(assignment)}
                  >
                    Giao bài bổ sung
                  </button>
                )}
              </div>
            )}
          </li>
        );
      })}
    </ul>
  );
}

export function Illustration({ image }: { image: AssignmentImage }) {
  const [failed, setFailed] = useState(false);
  if (failed)
    return (
      <span
        aria-hidden="true"
        className="from-brand-soft to-paper text-brand grid aspect-[480/307] w-36 place-items-center rounded-lg bg-gradient-to-br"
      >
        <IconUsers className="size-8" />
      </span>
    );
  return (
    <img
      src={image.src}
      alt={image.alt}
      width={image.width}
      height={image.height}
      loading="lazy"
      onError={() => setFailed(true)}
      className="aspect-[480/307] h-auto w-36 shrink-0 object-cover"
    />
  );
}
