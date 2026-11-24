import type { PlatformAdminApi } from "./api";
import { IconHistory, IconLock, IconSpinner, IconUnlock } from "./icons";
import { actionTypeNames, formatDate, statusName } from "./presentation";
import { useActionHistory } from "./usePlatformAdmin";

export function ActionHistory({
  api,
  accountId,
  workspaceId,
  revision,
}: {
  api: PlatformAdminApi;
  accountId?: string;
  workspaceId?: string;
  revision: number;
}) {
  const history = useActionHistory(api, { accountId, workspaceId }, revision);
  return (
    <section aria-labelledby="platform-admin-history" className="mt-6">
      <h3 id="platform-admin-history" className="flex items-center gap-2 font-bold">
        <IconHistory className="text-brand size-5" /> Lịch sử thao tác
      </h3>
      {history.phase === "loading" ? (
        <p role="status" className="text-muted mt-3 flex items-center gap-2 text-sm">
          <IconSpinner /> Đang tải lịch sử…
        </p>
      ) : history.phase === "forbidden" ? (
        <p className="text-muted mt-3 text-sm">Bạn không có quyền xem lịch sử thao tác.</p>
      ) : history.phase === "error" && !history.items.length ? (
        <p role="alert" className="text-danger mt-3 text-sm">
          {history.error}
        </p>
      ) : !history.items.length ? (
        <p className="text-muted mt-3 text-sm">Chưa có thao tác khóa/mở khóa nào.</p>
      ) : (
        <>
          <ol className="mt-3 grid gap-2">
            {history.items.map((item) => {
              const locked = item.actionType.endsWith("_LOCKED");
              return (
                <li
                  key={item.id}
                  className="border-line flex min-w-0 gap-3 rounded-xl border p-3 text-sm"
                >
                  <span
                    className={`grid size-8 shrink-0 place-items-center rounded-lg ${locked ? "bg-danger-soft text-danger" : "bg-success/10 text-success"}`}
                  >
                    {locked ? <IconLock /> : <IconUnlock />}
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="flex flex-wrap items-baseline gap-x-2 font-semibold">
                      {actionTypeNames[item.actionType]}
                      <span className="text-muted text-xs font-normal">
                        {statusName(item.previousStatus)} → {statusName(item.newStatus)}
                      </span>
                    </p>
                    <p className="mt-1 whitespace-pre-line break-words">{item.reason}</p>
                    <p className="text-muted mt-1 break-words text-xs">
                      {item.actor.email} ·{" "}
                      <time dateTime={item.occurredAt}>{formatDate(item.occurredAt)}</time>
                    </p>
                  </div>
                </li>
              );
            })}
          </ol>
          {history.error && (
            <p role="alert" className="text-danger mt-2 text-sm">
              {history.error}
            </p>
          )}
          {history.hasMore && (
            <button
              type="button"
              disabled={history.loadingMore}
              onClick={() => void history.loadMore()}
              className="border-line text-ink hover:bg-app focus-visible:ring-brand/30 mt-3 inline-flex cursor-pointer items-center gap-2 rounded-xl border px-4 py-2 text-sm font-semibold outline-none focus-visible:ring-4 active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-50"
            >
              {history.loadingMore && <IconSpinner />}
              {history.loadingMore ? "Đang tải…" : "Xem thêm"}
            </button>
          )}
        </>
      )}
    </section>
  );
}
