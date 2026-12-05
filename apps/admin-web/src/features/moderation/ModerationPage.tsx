import { useCallback, useId, useMemo, useRef, useState } from "react";
import { ActiveIndicator } from "@teachmate/ui";
import { AppealsPanel } from "./AppealsPanel";
import { moderationApi, type CaseStatus, type ModerationApi } from "./api";
import { ModerationBadge } from "./badges";
import { CaseDetail } from "./CaseDetail";
import { IconFlag } from "./icons";
import { caseStatuses, categories, formatDay } from "./presentation";
import { QueueEmpty, QueueError, QueueLoading, QueueMore } from "./QueueFeedback";
import { useModerationQueue } from "./useModerationQueue";

const tabs = ["OPEN", "RESOLVED", "DISMISSED", "APPEALS"] as const;
type Tab = (typeof tabs)[number];

export function ModerationPage({
  token,
  currentAccountId,
  mayModerate,
  mayLock,
}: {
  token: string;
  currentAccountId: string;
  mayModerate: boolean;
  mayLock: boolean;
}) {
  const [tab, setTab] = useState<Tab>("OPEN");
  const group = useId();
  const ref = useRef<(HTMLButtonElement | null)[]>([]);
  const api = useMemo(() => moderationApi(token), [token]);
  return (
    <div className="min-w-0 space-y-6">
      <header>
        <div className="text-brand mb-2 flex items-center gap-2 text-xs font-bold uppercase tracking-wider">
          <IconFlag /> An toàn
        </div>
        <h1 className="font-display text-3xl font-bold">Kiểm duyệt báo cáo</h1>
        <p className="text-muted mt-2 max-w-2xl text-sm">
          Mỗi quyết định cần lý do và được lưu vào nhật ký. Hồ sơ chờ người có quyền xem xét trước
          khi áp dụng biện pháp.
        </p>
      </header>
      {!mayModerate ? (
        <QueueError message="" denied onRetry={() => undefined} />
      ) : (
        <>
          <div
            role="tablist"
            aria-label="Trạng thái kiểm duyệt"
            className="border-line bg-paper flex flex-wrap gap-1 rounded-xl border p-1.5"
          >
            {tabs.map((item, index) => (
              <button
                type="button"
                key={item}
                id={`${group}-${item}`}
                ref={(node) => {
                  ref.current[index] = node;
                }}
                role="tab"
                aria-selected={tab === item}
                aria-controls={`${group}-panel`}
                tabIndex={tab === item ? 0 : -1}
                className={`focus-visible:ring-brand/30 relative isolate cursor-pointer rounded-lg px-3 py-2 text-sm font-semibold focus-visible:ring-4 ${tab === item ? "text-brand" : "text-muted hover:bg-app hover:text-ink"}`}
                onClick={() => setTab(item)}
                onKeyDown={(event) => {
                  const next =
                    event.key === "ArrowRight"
                      ? (index + 1) % tabs.length
                      : event.key === "ArrowLeft"
                        ? (index + tabs.length - 1) % tabs.length
                        : event.key === "Home"
                          ? 0
                          : event.key === "End"
                            ? tabs.length - 1
                            : null;
                  if (next === null) return;
                  event.preventDefault();
                  setTab(tabs[next]);
                  ref.current[next]?.focus();
                }}
              >
                {tab === item && <ActiveIndicator layoutId="moderation-tabs" />}
                {item === "APPEALS" ? "Khiếu nại" : caseStatuses[item]}
              </button>
            ))}
          </div>
          <div role="tabpanel" id={`${group}-panel`} aria-labelledby={`${group}-${tab}`}>
            {tab === "APPEALS" ? (
              <AppealsPanel api={api} currentAccountId={currentAccountId} mayLock={mayLock} />
            ) : (
              <CaseQueue
                key={tab}
                api={api}
                status={tab}
                currentAccountId={currentAccountId}
                mayLock={mayLock}
              />
            )}
          </div>
        </>
      )}
    </div>
  );
}

function CaseQueue({
  api,
  status,
  currentAccountId,
  mayLock,
}: {
  api: ModerationApi;
  status: CaseStatus;
  currentAccountId: string;
  mayLock: boolean;
}) {
  const load = useCallback(
    (cursor?: string, signal?: AbortSignal) => api.listCases({ status, cursor }, signal),
    [api, status],
  );
  const queue = useModerationQueue(load);
  const [selected, setSelected] = useState<string | null>(null);
  const selectedId = selected ?? queue.items[0]?.id ?? null;
  return (
    <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)]">
      <section
        className="border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-6"
        aria-label="Hàng đợi báo cáo"
      >
        <h2 className="font-display mb-4 text-lg font-semibold">
          Hồ sơ {caseStatuses[status].toLocaleLowerCase("vi")}
        </h2>
        {queue.loading ? (
          <QueueLoading />
        ) : queue.error ? (
          <QueueError
            message={queue.error.message}
            denied={queue.error.status === 403}
            onRetry={queue.reload}
          />
        ) : !queue.items.length ? (
          <QueueEmpty
            message={
              status === "OPEN"
                ? "Không có báo cáo đang chờ xử lý"
                : "Không có hồ sơ ở trạng thái này"
            }
          />
        ) : (
          <ul className="space-y-2">
            {queue.items.map((item) => (
              <li key={item.id}>
                <button
                  type="button"
                  onClick={() => setSelected(item.id)}
                  aria-pressed={selectedId === item.id}
                  className={`focus-visible:ring-brand/30 w-full min-w-0 cursor-pointer rounded-xl border p-3 text-left focus-visible:ring-4 ${selectedId === item.id ? "border-brand/40 bg-brand-soft/45" : "border-line hover:bg-app"}`}
                >
                  <div className="flex flex-wrap items-baseline justify-between gap-2">
                    <span className="wrap-anywhere min-w-0 text-sm font-semibold">
                      {item.target.displayName || "Tài khoản chưa có tên"}
                    </span>
                    <time className="text-muted text-xs" dateTime={item.openedAt}>
                      {formatDay(item.openedAt)}
                    </time>
                  </div>
                  <div className="mt-2 flex flex-wrap gap-2">
                    <ModerationBadge tone="brand">{item.reportCount} báo cáo</ModerationBadge>
                    {item.topCategory && (
                      <ModerationBadge>{categories[item.topCategory]}</ModerationBadge>
                    )}
                  </div>
                </button>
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
      </section>
      {selectedId && queue.error?.status !== 403 && (
        <CaseDetail
          key={selectedId}
          id={selectedId}
          api={api}
          currentAccountId={currentAccountId}
          mayLock={mayLock}
          onChanged={() => {
            setSelected(selectedId);
            queue.reload();
          }}
        />
      )}
    </div>
  );
}
