import { useEffect, useState } from "react";
import { publishPanelId } from "./AssessmentPublishPanel";
import { publicationBadge, summarizeBlockers } from "./publicationLabels";
import type { AssessmentPublicationState } from "./useAssessmentPublication";
import { IconAlert, IconCheck } from "./ui/icons";

/**
 * Sticky one-line publication status so teachers know whether the assessment can be
 * published without scrolling to the panel at the bottom of the page. It fades out while
 * the panel itself is on screen; its box stays to avoid shifting the page.
 */
export function AssessmentPublishBar({ state }: { state: AssessmentPublicationState }) {
  const panelVisible = usePanelVisible();
  const ready = state.readiness;
  const { failed } = summarizeBlockers(ready?.blockers ?? []);
  const badge = publicationBadge(ready);
  const summary = state.loading ? (
    <span className="text-muted">Đang kiểm tra đề…</span>
  ) : state.error || state.conflict ? (
    <span className="text-danger inline-flex items-center gap-1.5 font-medium">
      <IconAlert /> Chưa kiểm tra được đề
    </span>
  ) : !ready ? null : failed.length ? (
    <span className="text-danger inline-flex items-center gap-1.5 font-medium">
      <IconAlert /> {failed.length} mục cần xử lý
    </span>
  ) : ready.hasUnpublishedChanges ? (
    <span className="text-success inline-flex items-center gap-1.5 font-medium">
      <IconCheck /> Sẵn sàng phát hành
    </span>
  ) : (
    <span className="text-muted">Không có thay đổi mới</span>
  );
  return (
    <div
      role="region"
      aria-label="Trạng thái phát hành"
      inert={panelVisible || undefined}
      className={`border-line bg-paper/95 sticky top-16 z-30 flex min-w-0 flex-wrap items-center gap-x-3 gap-y-2 rounded-xl border px-4 py-2.5 text-sm shadow-sm backdrop-blur transition-opacity motion-reduce:transition-none sm:top-20 ${panelVisible ? "pointer-events-none opacity-0" : "opacity-100"}`}
    >
      <span
        className={`max-w-full break-words rounded-full border px-2.5 py-0.5 font-semibold ${badge.className}`}
      >
        {badge.label}
      </span>
      <span className="flex-1 whitespace-nowrap">{summary}</span>
      {state.canPublish ? (
        <button
          type="button"
          className="assessment-button assessment-button-primary ml-auto !min-h-0 !py-1.5 text-sm"
          onClick={() => state.setConfirmOpen(true)}
        >
          Phát hành…
        </button>
      ) : (
        <a
          href={`#${publishPanelId}`}
          className="text-brand whitespace-nowrap font-semibold underline-offset-2 hover:underline focus-visible:outline-2"
        >
          Xem chi tiết ↓
        </a>
      )}
    </div>
  );
}

function usePanelVisible() {
  const [visible, setVisible] = useState(false);
  useEffect(() => {
    const panel = document.getElementById(publishPanelId);
    if (!panel || typeof IntersectionObserver === "undefined") return;
    const observer = new IntersectionObserver(([entry]) => setVisible(entry.isIntersecting), {
      threshold: 0.15,
    });
    observer.observe(panel);
    return () => observer.disconnect();
  }, []);
  return visible;
}
