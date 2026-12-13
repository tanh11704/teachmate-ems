import type { ReactNode, RefObject } from "react";
import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Button, Dialog } from "@teachmate/ui";
import { studentName, time } from "../assignments/assignmentLabels";
import type { StudentTwinConcept, StudentTwinEvidence, StudentTwinMaturity } from "./api";
import { twinImages } from "./assets";
import { ChartIcon, ClockIcon, InfoIcon, LayersIcon } from "./icons";
import { masteryPercent, maturityLabels, points, qualityLabels, sourceLabels } from "./twinLabels";
import { useStudentTwin } from "./useStudentTwin";

const badge = "wrap-anywhere max-w-full rounded-full border px-2.5 py-0.5 text-xs font-semibold";
const neutralBadge = "border-line bg-app text-muted";

type Props = {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
  classroomName?: string;
  enrollmentId: string;
  rosterName?: string | null;
  onClose: () => void;
  fallbackFocusRef?: RefObject<HTMLElement | null>;
};

export function StudentTwinPanel({
  session,
  tenantId,
  classroomId,
  classroomName,
  enrollmentId,
  rosterName,
  onClose,
  fallbackFocusRef,
}: Props) {
  const { state, reload } = useStudentTwin(session, tenantId, classroomId, enrollmentId);
  const twin = state.kind === "ready" ? state.data : null;

  return (
    <Dialog title="Hồ sơ tiến triển" panel onClose={onClose} fallbackFocusRef={fallbackFocusRef}>
      <div className="border-line bg-app mb-4 grid min-w-0 gap-3 rounded-lg border p-3 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center">
        <div className="flex min-w-0 items-start gap-3">
          <span className="bg-brand-soft text-brand grid size-10 shrink-0 place-items-center rounded-lg">
            <ChartIcon />
          </span>
          <div className="min-w-0">
            <p className="text-ink wrap-anywhere font-semibold">
              {studentName(twin?.student.displayName ?? rosterName)}
            </p>
            {classroomName && <p className="text-muted wrap-anywhere text-sm">{classroomName}</p>}
          </div>
        </div>
        {twin && (
          <div className="flex min-w-0 flex-wrap items-center gap-2 sm:justify-end">
            {twin.asOf && (
              <span className="text-muted flex min-w-0 flex-wrap items-center gap-x-1.5 text-sm">
                <ClockIcon className="size-4 shrink-0" />
                Cập nhật lúc <time dateTime={twin.asOf}>{time(twin.asOf)}</time>
              </span>
            )}
            <span className={`${badge} border-line bg-paper text-ink`}>
              Chính sách {twin.policy.version}
            </span>
          </div>
        )}
      </div>

      {state.kind === "loading" && (
        <p role="status" className="text-muted text-sm">
          Đang tải hồ sơ…
        </p>
      )}
      {state.kind === "forbidden" && (
        <p role="alert" className="border-line bg-app rounded-lg border p-3 text-sm">
          Bạn không có quyền xem hồ sơ của học sinh này.
        </p>
      )}
      {state.kind === "notFound" && (
        <p role="alert" className="border-line bg-app rounded-lg border p-3 text-sm">
          Không tìm thấy học sinh trong lớp này.
        </p>
      )}
      {state.kind === "error" && (
        <div className="border-danger/25 bg-danger-soft flex flex-wrap items-center gap-3 rounded-lg border p-3">
          <p role="alert" className="min-w-0 flex-1 basis-48 text-sm">
            Không tải được hồ sơ tiến triển. Vui lòng thử lại.
          </p>
          <Button
            type="button"
            className="bg-paper hover:bg-app border-line w-full rounded-md border px-3 py-2 text-sm font-semibold sm:w-auto"
            onClick={reload}
          >
            Thử lại
          </Button>
        </div>
      )}

      {twin && (
        <div className="grid min-w-0 gap-4">
          {!twin.policy.configured && (
            <div className="border-info/40 bg-info/15 flex min-w-0 items-start gap-2 rounded-lg border p-3 text-sm">
              <InfoIcon className="size-5 shrink-0" />
              <p>
                Ngưỡng đủ dữ liệu đang chờ PO + Research chốt (D13). Hệ thống chưa kết luận mức
                thành thạo.
              </p>
            </div>
          )}
          <p className="text-muted text-sm">
            Thiếu bằng chứng không có nghĩa là yếu. Một bài ngắn điểm thấp chỉ là tín hiệu cần xem
            xét.
          </p>
          {twin.concepts.length ? (
            <ul
              aria-label="Tiến triển theo concept"
              className="grid min-w-0 items-start gap-3 lg:grid-cols-2"
            >
              {twin.concepts.map((concept) => (
                <ConceptCard key={concept.conceptId} concept={concept} />
              ))}
            </ul>
          ) : (
            <EmptyEvidence />
          )}
        </div>
      )}
    </Dialog>
  );
}

function ConceptCard({ concept }: { concept: StudentTwinConcept }) {
  const isNew = concept.maturity === "NEW";
  return (
    <li className="border-line bg-paper grid min-w-0 content-start gap-3 rounded-lg border p-4">
      <div className="flex min-w-0 flex-wrap items-start justify-between gap-2">
        <div className="min-w-0 flex-1 basis-32">
          <h3 className="text-ink wrap-anywhere text-base font-bold">{concept.name}</h3>
          <p className="text-muted wrap-anywhere text-sm">{concept.subjectName}</p>
        </div>
        <MaturityBadge value={concept.maturity} />
      </div>

      <div className="bg-app grid min-w-0 gap-1 rounded-md p-2.5 text-sm">
        {isNew ? (
          <p className="text-muted">Chưa được đánh giá — thiếu bằng chứng</p>
        ) : concept.masteryEstimate === null ? (
          <p className="text-muted">Chưa đủ bằng chứng để ước lượng</p>
        ) : (
          <p>
            Mức thành thạo{" "}
            <strong className="ml-1 tabular-nums">{masteryPercent(concept.masteryEstimate)}</strong>
          </p>
        )}
        <p className="text-muted tabular-nums">
          {concept.attemptCount} bài · {concept.validItemCount} câu hợp lệ
        </p>
      </div>

      {concept.sources.length > 0 && (
        <ul aria-label="Nguồn bằng chứng" className="flex flex-wrap gap-1.5">
          {concept.sources.map((source) => (
            <li className={`${badge} ${neutralBadge}`} key={source}>
              {sourceLabels[source]}
            </li>
          ))}
        </ul>
      )}
      {concept.evidence.length > 0 && (
        <Timeline
          label={`Bằng chứng (${concept.evidence.length})`}
          icon={<LayersIcon className="size-4 shrink-0" />}
        >
          {concept.evidence.map((evidence, index) => (
            <EvidencePoint
              key={`${evidence.attemptId}:${index}`}
              evidence={evidence}
              showScore={!isNew}
            />
          ))}
        </Timeline>
      )}
      {concept.history.length > 0 && (
        <Timeline label="Lịch sử trạng thái" icon={<ClockIcon className="size-4 shrink-0" />}>
          {concept.history.map((point, index) => (
            <li key={`${point.asOf}:${index}`} className="grid min-w-0 gap-1">
              <div className="flex flex-wrap items-center gap-2">
                <time dateTime={point.asOf} className="text-muted">
                  {time(point.asOf)}
                </time>
                <MaturityBadge value={point.maturity} />
              </div>
              <p className="text-muted wrap-anywhere">
                {point.attemptCount} bài · Chính sách {point.policyVersion}
              </p>
            </li>
          ))}
        </Timeline>
      )}
    </li>
  );
}

function Timeline({
  label,
  icon,
  children,
}: {
  label: string;
  icon: ReactNode;
  children: ReactNode;
}) {
  return (
    <details className="border-line min-w-0 border-t pt-1">
      <summary className="hover:bg-brand-soft cursor-pointer rounded-md px-2 py-2 text-sm font-semibold">
        <span className="inline-flex items-center gap-1.5 align-middle">
          {icon}
          {label}
        </span>
      </summary>
      <ol className="border-line ml-3 grid min-w-0 gap-3 border-l py-2 pl-3 text-sm">{children}</ol>
    </details>
  );
}

function MaturityBadge({ value }: { value: StudentTwinMaturity }) {
  const { label, classes } = maturityLabels[value];
  return <span className={`${badge} ${classes}`}>{label}</span>;
}

function EvidencePoint({
  evidence,
  showScore,
}: {
  evidence: StudentTwinEvidence;
  showScore: boolean;
}) {
  const quality = qualityLabels[evidence.quality];
  return (
    <li className="grid min-w-0 gap-1">
      <div className="flex min-w-0 flex-wrap items-center gap-1.5">
        <time dateTime={evidence.observedAt} className="text-muted">
          {time(evidence.observedAt)}
        </time>
        <span className={`${badge} ${neutralBadge}`}>{sourceLabels[evidence.sourceType]}</span>
        <span className={`${badge} ${quality.classes}`}>{quality.label}</span>
      </div>
      {showScore && (
        <p className="font-semibold tabular-nums">
          {evidence.quality === "PENDING_MANUAL_REVIEW" && "Đã chấm "}
          {points(evidence.earnedScore)} / {points(evidence.maxScore)} điểm
        </p>
      )}
      <p className="text-muted">
        {evidence.answeredCount} đã trả lời · {evidence.unansweredCount} bỏ trống
        {evidence.pendingReviewCount > 0 && ` · ${evidence.pendingReviewCount} chờ chấm`}
      </p>
      <p className="text-muted wrap-anywhere">Chính sách {evidence.policyVersion}</p>
    </li>
  );
}

function EmptyEvidence() {
  const [imageFailed, setImageFailed] = useState(false);
  const image = twinImages.emptyEvidence;
  return (
    <div className="border-line grid min-w-0 justify-items-center gap-3 rounded-lg border p-4 text-center">
      {imageFailed ? (
        <div
          aria-hidden="true"
          className="from-brand-soft to-info/15 bg-linear-to-br grid aspect-[480/307] w-full max-w-xs place-items-center rounded-lg"
        >
          <ChartIcon className="text-brand size-10" />
        </div>
      ) : (
        <img
          {...image}
          loading="lazy"
          className="aspect-[480/307] w-full max-w-xs rounded-lg object-cover"
          onError={() => setImageFailed(true)}
        />
      )}
      <p className="text-muted text-sm">Học sinh chưa có kết quả bài làm hợp lệ trong lớp này.</p>
    </div>
  );
}
