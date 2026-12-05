import { Button } from "@teachmate/ui";
import { useEffect, useState } from "react";
import {
  moderationProblem,
  moderationTime,
  type ModerationNotice,
  type PersonalModerationApi,
} from "@teachmate/api-client/moderation";

export function ModerationNotices({ api }: { api: PersonalModerationApi }) {
  const [items, setItems] = useState<ModerationNotice[] | null>(null);
  const [page, setPage] = useState(0);
  const [hasNext, setHasNext] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState("");
  const [rowError, setRowError] = useState<string | null>(null);
  const [reading, setReading] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    void api.notices(0, controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) {
          setItems(data.items);
          setPage(data.page);
          setHasNext(data.hasNext);
        }
      },
      (cause: unknown) => {
        if (!controller.signal.aborted)
          setError(moderationProblem(cause, "Không thể tải thông báo."));
      },
    );
    return () => controller.abort();
  }, [api, revision]);

  async function more() {
    setLoadingMore(true);
    setError("");
    try {
      const data = await api.notices(page + 1);
      setItems((current) => [
        ...(current ?? []),
        ...data.items.filter((item) => !current?.some((old) => old.id === item.id)),
      ]);
      setPage(data.page);
      setHasNext(data.hasNext);
    } catch (cause) {
      setError(moderationProblem(cause, "Không thể tải trang tiếp theo."));
    } finally {
      setLoadingMore(false);
    }
  }

  async function read(id: string) {
    setReading(id);
    setRowError(null);
    try {
      const item = await api.readNotice(id);
      setItems((current) => current?.map((old) => (old.id === id ? item : old)) ?? null);
    } catch (cause) {
      setRowError(moderationProblem(cause, "Không thể đánh dấu đã đọc."));
    } finally {
      setReading(null);
    }
  }

  return (
    <div className="space-y-3">
      {error && (
        <p role="alert" className="bg-danger-soft text-danger rounded-xl p-3 text-sm">
          {error}
        </p>
      )}
      {rowError && (
        <p role="alert" className="bg-danger-soft text-danger rounded-xl p-3 text-sm">
          {rowError}
        </p>
      )}
      {!items ? (
        error ? (
          <Button
            onClick={() => {
              setError("");
              setRevision((n) => n + 1);
            }}
            className="border-line hover:bg-paper rounded-lg border px-4 py-2"
          >
            Thử lại
          </Button>
        ) : (
          <p role="status" className="text-muted">
            Đang tải thông báo…
          </p>
        )
      ) : !items.length ? (
        <p className="border-line bg-paper text-muted rounded-2xl border p-6">
          Bạn chưa có thông báo kiểm duyệt.
        </p>
      ) : (
        <ul className="grid gap-3">
          {items.map((item) => (
            <li
              key={item.id}
              className="border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-6"
            >
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <h2 className="wrap-anywhere text-base font-semibold">{item.title}</h2>
                <time className="text-muted text-xs" dateTime={item.createdAt}>
                  {moderationTime(item.createdAt)}
                </time>
              </div>
              <p className="text-muted wrap-anywhere mt-2 whitespace-pre-wrap text-sm">
                {item.body}
              </p>
              {item.readAt ? (
                <p className="text-muted mt-3 text-xs">Đã đọc</p>
              ) : (
                <Button
                  className="border-line text-brand hover:bg-brand-soft mt-3 w-full rounded-lg border px-4 py-2 text-sm font-semibold disabled:opacity-60 sm:w-auto"
                  disabled={reading !== null}
                  onClick={() => void read(item.id)}
                >
                  {reading === item.id ? "Đang lưu…" : "Đánh dấu đã đọc"}
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {items && hasNext && (
        <Button
          className="border-line hover:bg-paper w-full rounded-lg border px-4 py-2 disabled:opacity-60 sm:w-auto"
          disabled={loadingMore}
          onClick={() => void more()}
        >
          {loadingMore ? "Đang tải…" : error ? "Thử lại trang tiếp theo" : "Xem thêm"}
        </Button>
      )}
    </div>
  );
}
