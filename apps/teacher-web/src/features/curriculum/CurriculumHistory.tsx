import type { LoginSession } from "@teachmate/auth";
import { Dialog } from "@teachmate/ui";
import { useIsPresent } from "framer-motion";
import { changeTime, curriculumChangeText, groupCurriculumChanges } from "./curriculumChangeText";
import { useCurriculumChanges, type CurriculumHistoryTarget } from "./useCurriculumChanges";

export function CurriculumHistory({
  session,
  tenantId,
  target,
  onClose,
}: {
  session: LoginSession;
  tenantId: string;
  target: CurriculumHistoryTarget;
  onClose: () => void;
}) {
  // Stop reads as soon as closing starts, including the dialog's exit animation.
  const present = useIsPresent();
  const state = useCurriculumChanges(session, tenantId, target, present);
  return (
    <Dialog
      title="Lịch sử thay đổi"
      description={`${target.nodeType === "SUBJECT" ? "Môn" : "Khái niệm"}: ${target.name}`}
      panel
      onClose={onClose}
    >
      <p className="text-muted text-sm">Mới nhất trước · Giờ Việt Nam</p>
      {state.loading ? (
        <p className="mt-6" role="status">
          Đang tải lịch sử thay đổi…
        </p>
      ) : state.error ? (
        <div className="bg-danger-soft text-danger mt-6 rounded-md p-4" role="alert">
          <p>{state.error}</p>
          {state.canRetry && (
            <button
              type="button"
              className={`${historyButton} mt-3`}
              disabled={!present}
              onClick={state.retry}
            >
              Thử lại
            </button>
          )}
        </div>
      ) : state.data?.items.length ? (
        <div className="mt-6 grid gap-6">
          {groupCurriculumChanges(state.data.items).map(([day, items]) => (
            <section key={day} aria-label={`Thay đổi ngày ${day}`}>
              <h3 className="text-muted font-semibold">{day}</h3>
              <ol className="border-line mt-2 divide-y rounded-md border px-4">
                {items.map((change) => (
                  <li key={change.id} className="border-line flex flex-wrap items-start gap-2 py-4">
                    <time className="text-muted text-sm" dateTime={change.occurredAt}>
                      {changeTime(change.occurredAt)}
                    </time>
                    <p className="min-w-0 flex-1 basis-48 break-words">
                      {curriculumChangeText(change)}
                    </p>
                  </li>
                ))}
              </ol>
            </section>
          ))}
        </div>
      ) : (
        <p className="mt-6" role="status">
          Chưa có thay đổi nào
        </p>
      )}
      <nav
        aria-label="Phân trang lịch sử"
        className="border-line mt-6 flex flex-wrap items-center justify-between gap-3 border-t pt-4"
      >
        <button
          type="button"
          className={historyButton}
          disabled={!present || state.loading || state.page === 0}
          onClick={state.previous}
        >
          Trang trước
        </button>
        <p aria-live="polite" className="text-muted text-sm">
          Trang {state.page + 1}
          {state.data ? ` / ${Math.max(1, state.data.totalPages)}` : ""}
        </p>
        <button
          type="button"
          className={historyButton}
          disabled={!present || state.loading || !state.data?.hasNext}
          onClick={state.next}
        >
          Trang sau
        </button>
      </nav>
    </Dialog>
  );
}

const historyButton =
  "border-line bg-paper text-ink enabled:hover:bg-app min-h-10 rounded-md border px-3 py-2 text-sm font-semibold disabled:cursor-not-allowed disabled:opacity-40";
