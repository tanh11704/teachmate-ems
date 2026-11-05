import { secondaryButton } from "./InlineName";
import { HISTORY_SIZE, type Publishing } from "./usePublishing";

const time = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  dateStyle: "medium",
  timeStyle: "short",
});

export function ReleaseHistory({
  publishing,
  accountId,
}: {
  publishing: Publishing;
  accountId: string;
}) {
  const page = publishing.history;
  return (
    <section aria-labelledby="release-history-title" className="border-line mt-12 border-t pt-8">
      <h2 className="text-xl font-bold" id="release-history-title">
        Lịch sử phát hành
      </h2>
      <p className="text-muted mt-1">Mới nhất ở trên. Giờ Việt Nam.</p>
      {publishing.loadingHistory ? (
        <p className="mt-4" role="status">
          Đang tải lịch sử phát hành…
        </p>
      ) : publishing.historyError ? (
        <div className="bg-danger-soft text-danger mt-4 rounded-md p-4" role="alert">
          <p>{publishing.historyError}</p>
          <button className={`${secondaryButton} mt-3`} onClick={publishing.reload} type="button">
            Thử lại
          </button>
        </div>
      ) : !page?.items.length ? (
        <p className="text-muted mt-4">Chưa phát hành lần nào.</p>
      ) : (
        <ol className="mt-4 grid gap-3">
          {page.items.map((release) => (
            <li className="border-line bg-paper rounded-xl border p-4" key={release.id}>
              <p className="font-bold">Phiên bản {release.version}</p>
              <p className="text-muted text-sm">
                <time dateTime={release.publishedAt}>
                  {time.format(new Date(release.publishedAt))}
                </time>
                {" · "}
                {release.publishedBy === accountId ? "Bạn" : "Quản trị viên khác"}
              </p>
              <p className="mt-2 whitespace-pre-line break-words">{release.note}</p>
            </li>
          ))}
        </ol>
      )}
      {page?.hasNext && (
        <p className="text-muted mt-3 text-sm">
          Đang hiện {HISTORY_SIZE} phiên bản gần nhất trên tổng số {page.totalItems}.
        </p>
      )}
    </section>
  );
}
