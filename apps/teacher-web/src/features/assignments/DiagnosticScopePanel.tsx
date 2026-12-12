import { useId, useState } from "react";
import { IconAlert, IconInfo, IconLayers } from "../assessments/ui/icons";
import type { AssignmentDiagnosticScope } from "./api";
import { time } from "./assignmentLabels";
import { useDiagnosticScope } from "./useDiagnosticScope";

const button =
  "assessment-button w-full cursor-pointer px-3 py-1.5 text-sm active:translate-y-px sm:w-auto";

export function DiagnosticScopePanel({
  assessmentId,
  assignmentId,
  initiallyExpanded = false,
}: {
  assessmentId: string;
  assignmentId: string;
  initiallyExpanded?: boolean;
}) {
  const [expanded, setExpanded] = useState(initiallyExpanded);
  const id = useId();
  const { state, reload } = useDiagnosticScope(assessmentId, assignmentId, expanded);

  return (
    <div className="min-w-0">
      <button
        type="button"
        data-diagnostic-scope-toggle={assignmentId}
        aria-controls={id}
        aria-expanded={expanded}
        className={button}
        onClick={() => setExpanded((current) => !current)}
      >
        {expanded ? "Ẩn phạm vi" : "Xem phạm vi kiểm tra"}
      </button>
      <section
        id={id}
        aria-label="Phạm vi kiểm tra"
        hidden={!expanded}
        className="border-line bg-app mt-2 min-w-0 rounded-lg border p-3"
      >
        {state.status === "loading" && (
          <p role="status" className="text-muted text-sm">
            Đang tải phạm vi…
          </p>
        )}
        {state.status === "ready" && <ScopeCoverage scope={state.scope} />}
        {state.status === "forbidden" && (
          <div role="alert" className="blueprint-callout blueprint-callout-danger">
            <IconAlert className="size-4 shrink-0" />
            <p className="min-w-0 flex-1 break-words">Bạn không có quyền xem phạm vi kiểm tra.</p>
          </div>
        )}
        {state.status === "error" && (
          <div className="blueprint-callout blueprint-callout-danger">
            <IconAlert className="size-4 shrink-0" />
            <p role="alert" className="min-w-0 flex-1 basis-32 break-words">
              {state.message}
            </p>
            <button type="button" className={button} onClick={reload}>
              Thử lại
            </button>
          </div>
        )}
      </section>
    </div>
  );
}

function ScopeCoverage({ scope }: { scope: AssignmentDiagnosticScope }) {
  const uncovered = new Set(scope.uncoveredConceptIds);
  return (
    <div className="grid min-w-0 gap-3">
      <div className="grid min-w-0 gap-1">
        <p className="text-ink flex min-w-0 items-start gap-2 text-sm font-semibold">
          <IconLayers className="text-brand mt-0.5 size-4 shrink-0" />
          <span className="min-w-0 break-words">
            Phạm vi đã xác nhận · {scope.concepts.length} concept · {scope.questionCount} câu
          </span>
        </p>
        <p className="text-muted break-words text-xs">
          Xác nhận lúc{" "}
          <time dateTime={scope.conceptsConfirmedAt}>{time(scope.conceptsConfirmedAt)}</time>
        </p>
      </div>
      {scope.concepts.length === 0 ? (
        <p className="text-muted text-sm">Chưa có concept trong phạm vi.</p>
      ) : (
        <ul aria-label="Concept đã xác nhận" className="flex min-w-0 flex-wrap gap-2">
          {scope.concepts.map((concept) => {
            const missing = uncovered.has(concept.conceptId);
            const tone = missing
              ? "border-attention/50 bg-attention/15 text-ink"
              : "border-brand/20 bg-brand-soft text-brand";
            return (
              <li
                key={concept.conceptId}
                className={`flex min-w-0 max-w-full flex-wrap items-baseline gap-x-1.5 rounded-full border px-2.5 py-0.5 text-xs font-semibold ${tone}`}
              >
                <span className="min-w-0 max-w-full break-words">
                  {concept.name ?? "Concept không còn hiển thị"}
                </span>
                {missing ? (
                  <span className="inline-flex max-w-full items-center gap-1">
                    <IconAlert className="size-3 shrink-0" /> Chưa có câu hỏi
                  </span>
                ) : (
                  <span>· {concept.questionCount} câu</span>
                )}
              </li>
            );
          })}
        </ul>
      )}
      {scope.outOfScopeQuestionCount > 0 && (
        <p className="blueprint-callout">
          <IconInfo className="text-brand size-4 shrink-0" />
          <span className="min-w-0 flex-1 break-words">
            {scope.outOfScopeQuestionCount} câu ngoài phạm vi
          </span>
        </p>
      )}
      <p className="blueprint-callout">
        <IconInfo className="text-brand size-4 shrink-0" />
        <span className="min-w-0 flex-1 basis-32 break-words">
          Kết quả theo phạm vi sẽ hiển thị khi học sinh nộp bài và bài được chấm. Chưa có kết quả
          không có nghĩa là học sinh học yếu.
        </span>
      </p>
    </div>
  );
}
