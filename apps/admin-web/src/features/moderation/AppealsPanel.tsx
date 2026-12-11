import { useCallback, useState } from "react";
import { Button } from "@teachmate/ui";
import type { Appeal, AppealStatus, ModerationApi, Outcome } from "./api";
import { ModerationBadge } from "./badges";
import { CaseDetail } from "./CaseDetail";
import { DecisionDialog } from "./DecisionDialog";
import { IconHistory } from "./icons";
import { actions, appealStatuses, formatTime, outcomes } from "./presentation";
import { QueueEmpty, QueueError, QueueLoading, QueueMore } from "./QueueFeedback";
import { useModerationQueue } from "./useModerationQueue";

const statuses = ["OPEN", "UPHELD", "OVERTURNED"] as const;

export function AppealsPanel(props: {
  api: ModerationApi;
  mayLock: boolean;
  currentAccountId: string;
}) {
  const [status, setStatus] = useState<AppealStatus>("OPEN");
  return (
    <section className="border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-6">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <h2 className="font-display flex items-center gap-2 text-lg font-semibold">
          <IconHistory className="text-brand size-5" /> Khiếu nại
        </h2>
        <label className="flex w-full flex-wrap items-center gap-2 text-sm sm:w-auto">
          <span className="text-muted">Trạng thái</span>
          <select
            value={status}
            onChange={(event) => setStatus(event.target.value as AppealStatus)}
            className="border-line bg-paper focus-visible:ring-brand/30 w-full min-w-0 cursor-pointer rounded-lg border px-3 py-2 focus-visible:ring-4 sm:w-auto"
          >
            {statuses.map((item) => (
              <option key={item} value={item}>
                {appealStatuses[item]}
              </option>
            ))}
          </select>
        </label>
      </div>
      <AppealList key={status} {...props} status={status} />
    </section>
  );
}

function AppealList({
  api,
  status,
  mayLock,
  currentAccountId,
}: {
  api: ModerationApi;
  status: AppealStatus;
  mayLock: boolean;
  currentAccountId: string;
}) {
  const load = useCallback(
    (cursor?: string, signal?: AbortSignal) => api.listAppeals({ status, cursor }, signal),
    [api, status],
  );
  const queue = useModerationQueue(load);
  const [caseId, setCaseId] = useState<string | null>(null);
  const [selection, setSelection] = useState<{ appeal: Appeal; outcome: Outcome } | null>(null);
  const [message, setMessage] = useState("");

  function finish(conflict: boolean) {
    setSelection(null);
    setMessage(
      conflict ? "Khiếu nại vừa thay đổi. Đã tải lại danh sách." : "Đã ghi kết quả khiếu nại.",
    );
    queue.reload();
  }

  return (
    <>
      {message && (
        <p role="status" className="bg-brand-soft text-brand mb-4 rounded-xl p-3 text-sm">
          {message}
        </p>
      )}
      {queue.loading ? (
        <QueueLoading />
      ) : queue.error ? (
        <QueueError
          message={queue.error.message}
          denied={queue.error.status === 403}
          onRetry={queue.reload}
        />
      ) : queue.items.length === 0 ? (
        <QueueEmpty
          message={
            status === "OPEN"
              ? "Không có khiếu nại đang chờ xử lý"
              : "Không có khiếu nại ở trạng thái này"
          }
        />
      ) : (
        <ul className="grid gap-3 lg:grid-cols-2">
          {queue.items.map((appeal) => (
            <li key={appeal.id} className="border-line min-w-0 rounded-xl border p-4">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div className="min-w-0">
                  <h3 className="wrap-anywhere font-semibold">
                    {appeal.target.displayName || "Tài khoản chưa có tên"}
                  </h3>
                  <p className="text-muted mt-1 text-xs">
                    {actions[appeal.action]} · {formatTime(appeal.createdAt)}
                  </p>
                </div>
                <ModerationBadge tone={appeal.status === "OPEN" ? "brand" : "neutral"}>
                  {appealStatuses[appeal.status]}
                </ModerationBadge>
              </div>
              <p className="bg-app wrap-anywhere mt-3 whitespace-pre-wrap rounded-lg p-3 text-sm">
                {appeal.statement}
              </p>
              {appeal.resolutionReason && (
                <p className="text-muted wrap-anywhere mt-2 text-sm">
                  Lý do giải quyết · {appeal.resolutionReason}
                </p>
              )}
              {appeal.resolver?.email && (
                <p className="text-muted wrap-anywhere mt-1 text-xs">{appeal.resolver.email}</p>
              )}
              <div className="mt-4 flex flex-wrap gap-2">
                <Button
                  aria-expanded={caseId === appeal.caseId}
                  className="border-line text-brand hover:bg-brand-soft w-full rounded-lg border px-3 py-2 text-sm font-semibold sm:w-auto"
                  onClick={() =>
                    setCaseId((current) => (current === appeal.caseId ? null : appeal.caseId))
                  }
                >
                  {caseId === appeal.caseId ? "Đóng hồ sơ gốc" : "Xem hồ sơ gốc"}
                </Button>
                {appeal.status === "OPEN" && appeal.target.id !== currentAccountId && (
                  <>
                    <Button
                      className="border-line hover:bg-app w-full rounded-lg border px-3 py-2 text-sm font-semibold sm:w-auto"
                      onClick={() => setSelection({ appeal, outcome: "UPHOLD" })}
                    >
                      {outcomes.UPHOLD}
                    </Button>
                    {(appeal.action !== "LOCK" || mayLock) && (
                      <Button
                        className="border-brand/25 bg-brand-soft text-brand hover:bg-brand/15 w-full rounded-lg border px-3 py-2 text-sm font-semibold sm:w-auto"
                        onClick={() => setSelection({ appeal, outcome: "OVERTURN" })}
                      >
                        {outcomes.OVERTURN}
                      </Button>
                    )}
                  </>
                )}
              </div>
              {caseId === appeal.caseId && (
                <div className="mt-4">
                  <CaseDetail
                    id={appeal.caseId}
                    api={api}
                    currentAccountId={currentAccountId}
                    mayLock={mayLock}
                    readOnly
                  />
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
      {!queue.loading && !queue.error && queue.cursor && (
        <QueueMore
          pending={queue.loadingMore}
          error={queue.moreError}
          onMore={() => void queue.loadMore()}
        />
      )}
      {selection && (
        <DecisionDialog
          label={outcomes[selection.outcome]}
          target={selection.appeal.target.displayName || "Tài khoản chưa có tên"}
          consequences={[
            "Tài khoản nhận thông báo kết quả khiếu nại.",
            ...(selection.outcome === "OVERTURN" && selection.appeal.action === "LOCK"
              ? ["Hệ thống chỉ mở khóa nếu lệnh khóa gốc còn hiệu lực."]
              : []),
            ...(selection.outcome === "OVERTURN" && selection.appeal.action === "HIDE_AVATAR"
              ? ["Người dùng có thể tải lại ảnh đại diện sau khi có kết quả."]
              : []),
          ]}
          submit={(reason) => api.resolve(selection.appeal.id, selection.outcome, reason)}
          onClose={() => setSelection(null)}
          onDone={() => finish(false)}
          onConflict={() => finish(true)}
        />
      )}
    </>
  );
}
