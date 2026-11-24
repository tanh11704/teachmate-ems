import { useId } from "react";
import { ConfirmDialog } from "@teachmate/ui";
import type { Assessment } from "./api";
import type { AssessmentPublicationState } from "./useAssessmentPublication";
import { blockerActions, publicationBadge, summarizeBlockers } from "./publicationLabels";
import { warningLabels } from "./policyLabels";
import { IconSend, IconCheck, IconAlert } from "./ui/icons";
import emptyImage from "./assets/publish-empty.png";
import successImage from "./assets/publish-success.png";
export const publishPanelId = "assessment-publish";

export function AssessmentPublishPanel({
  assessment,
  state,
}: {
  assessment: Assessment;
  state: AssessmentPublicationState;
}) {
  const titleId = useId(),
    reasonId = useId();
  const ready = state.readiness;
  const next = (ready?.latestPublication?.revisionNumber ?? 0) + 1;
  const { failed, passed, total } = summarizeBlockers(ready?.blockers ?? []);
  const failedCount = failed.length;
  const badge = publicationBadge(ready);
  // With no items the illustration replaces the "no items" blocker card.
  const empty = ready?.itemCount === 0;
  const shownFailed = empty
    ? failed
        .map((g) => ({
          ...g,
          blockers: g.blockers.filter((b) => b.code !== "ASSESSMENT_HAS_NO_ITEMS"),
        }))
        .filter((g) => g.blockers.length > 0)
    : failed;
  const reason = state.conflict
    ? "Đề đã thay đổi. Tải lại trước khi phát hành."
    : !ready
      ? ""
      : ready.blockers.length
        ? `Khắc phục ${failedCount} mục ở trên để phát hành.`
        : !ready.itemCount
          ? "Thêm câu hỏi vào đề rồi lưu danh sách."
          : !ready.hasUnpublishedChanges
            ? `Không có thay đổi mới kể từ bản ${ready.latestPublication?.revisionNumber ?? 1}.`
            : "";
  return (
    <section
      id={publishPanelId}
      aria-labelledby={titleId}
      className="assessment-composer border-line bg-paper min-w-0 scroll-mt-6 rounded-xl border p-4 sm:p-5"
    >
      <header className="flex min-w-0 items-start gap-3">
        <span className="bg-brand-soft text-brand shrink-0 rounded-lg p-2">
          <IconSend className="size-5" />
        </span>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h2 id={titleId} className="mr-auto text-lg font-bold">
              Kiểm tra và phát hành
            </h2>
            <span
              className={`max-w-full break-words rounded-full border px-3 py-1 text-sm font-semibold ${badge.className}`}
            >
              {badge.label}
            </span>
          </div>
          {ready && (
            <p className="text-muted mt-1 flex flex-wrap gap-x-1.5 text-sm">
              <span className="text-ink font-semibold">
                {ready.itemCount} câu · {ready.totalPoints} điểm
              </span>
              <span aria-hidden="true">·</span>
              <span className="whitespace-nowrap">Mở {time(ready.opensAt)}</span>
              <span aria-hidden="true">→</span>
              <span className="whitespace-nowrap">đóng {time(ready.closesAt)}</span>
            </p>
          )}
        </div>
      </header>
      {state.loading && <p role="status">Đang kiểm tra đề…</p>}
      {state.error && (
        <div role="alert" className="blueprint-callout blueprint-callout-danger">
          <IconAlert />
          <span className="min-w-0 flex-1">{state.error}</span>
          <button
            type="button"
            className="assessment-button"
            onClick={state.reload}
            disabled={state.busy}
          >
            {state.conflict ? "Tải lại" : "Thử lại"}
          </button>
        </div>
      )}
      {ready && (
        <>
          {empty && (
            <div className="blueprint-empty">
              <img src={emptyImage} alt="" width={480} height={307} loading="lazy" />
              <p className="font-semibold">Đề chưa có câu hỏi.</p>
              {state.canManage && (
                <a
                  href={blockerActions.ASSESSMENT_HAS_NO_ITEMS!.href}
                  className="text-brand text-sm font-semibold underline-offset-2 hover:underline focus-visible:outline-2"
                >
                  Thêm câu hỏi ↑
                </a>
              )}
            </div>
          )}
          {shownFailed.length > 0 && (
            <ul className="grid gap-3" aria-label="Điều kiện chưa đạt">
              {shownFailed.map((group) => (
                <li key={group.label} className="blueprint-callout blueprint-callout-danger">
                  <div className="w-full min-w-0">
                    <div className="flex items-center gap-2 font-semibold">
                      <IconAlert className="text-danger size-5" />
                      {group.label}
                    </div>
                    <ul className="mt-1.5 grid gap-1.5 pl-7">
                      {group.blockers.map((b, i) => {
                        const position = b.field.match(/items\/(\d+)/)?.[1];
                        const action = blockerActions[b.code];
                        return (
                          <li key={`${b.field}-${i}`} className="text-ink break-words">
                            {position !== undefined && (
                              <a
                                className="bg-brand-soft text-brand mr-2 inline-block rounded-md px-1.5 py-0.5 text-xs font-semibold hover:underline focus-visible:outline-2"
                                href={`#assessment-item-${assessment.id}-${position}`}
                              >
                                Câu {Number(position) + 1}
                              </a>
                            )}
                            {b.message}
                            {position === undefined && action && state.canManage && (
                              <a
                                className="text-brand ml-2 whitespace-nowrap font-semibold underline-offset-2 hover:underline focus-visible:outline-2"
                                href={action.href}
                              >
                                {action.label} →
                              </a>
                            )}
                          </li>
                        );
                      })}
                    </ul>
                  </div>
                </li>
              ))}
            </ul>
          )}
          <div className="flex min-w-0 flex-wrap items-center gap-2 text-sm">
            <span className={failedCount ? "text-muted" : "text-success font-semibold"}>
              Đạt {passed.length}/{total} điều kiện
            </span>
            <ul className="flex min-w-0 flex-wrap gap-2" aria-label="Điều kiện đã đạt">
              {passed.map((group) => (
                <li
                  key={group.label}
                  className="border-success/30 bg-success/10 text-success inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 font-medium"
                >
                  <IconCheck className="size-4" />
                  {group.label}
                </li>
              ))}
            </ul>
          </div>
          {ready.warnings.length > 0 && (
            <ul className="blueprint-callout blueprint-callout-warning grid gap-1.5">
              {ready.warnings.map((w) => (
                <li key={w} className="flex gap-2">
                  <IconAlert />
                  {warningLabels[w]}
                </li>
              ))}
            </ul>
          )}
          {!state.canManage ? (
            <p className="text-muted text-sm">Bạn chỉ có quyền xem kết quả kiểm tra.</p>
          ) : (
            <div className="border-line flex flex-wrap items-center gap-3 border-t pt-4">
              <p
                id={reasonId}
                className={`min-w-0 flex-1 text-sm ${failedCount || state.conflict ? "text-danger" : "text-muted"}`}
              >
                {reason}
              </p>
              <button
                type="button"
                className="assessment-button assessment-button-primary ml-auto"
                disabled={!state.canPublish}
                aria-describedby={reasonId}
                onClick={() => state.setConfirmOpen(true)}
              >
                {state.busy ? (
                  <>
                    <span className="size-4 animate-spin rounded-full border-2 border-current border-t-transparent motion-reduce:animate-none" />
                    Đang phát hành…
                  </>
                ) : (
                  "Phát hành đề"
                )}
              </button>
            </div>
          )}
        </>
      )}
      {state.success && (
        <div
          role="status"
          className="blueprint-callout blueprint-callout-success flex-col text-center sm:flex-row sm:text-left"
        >
          <img
            src={successImage}
            alt=""
            width={480}
            height={307}
            loading="lazy"
            className="h-auto w-36 shrink-0"
          />
          <p className="min-w-0 flex-1">
            <strong className="block text-base">
              Đã phát hành bản {state.success.revisionNumber} lúc {time(state.success.publishedAt)}
            </strong>
            Bản này không đổi nữa; sửa đề sẽ tạo bản mới khi phát hành lại.
          </p>
        </div>
      )}
      {state.confirmOpen && ready && (
        <ConfirmDialog
          title={`Phát hành bản ${next}?`}
          description={`${ready.itemCount} câu · ${ready.totalPoints} điểm · cấu hình v${ready.policyVersion}, danh sách v${ready.itemsVersion}. Bài làm và giao bài đang dùng bản cũ không thay đổi.`}
          confirmLabel="Phát hành"
          busy={state.busy}
          onCancel={() => state.setConfirmOpen(false)}
          onConfirm={() => void state.publish()}
        >
          <p>
            Người chấm của đề này sẽ xem được nội dung và đáp án của đúng phiên bản câu hỏi được
            ghim, kể cả câu hỏi riêng tư.
          </p>
          {ready.warnings.map((w) => (
            <p key={w} className="text-muted mt-2">
              {warningLabels[w]}
            </p>
          ))}
        </ConfirmDialog>
      )}
    </section>
  );
}
function time(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}
