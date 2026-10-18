import type { LoginSession } from "@teachmate/auth";
import { useMyClassrooms } from "./useMyClassrooms";
export function MyClassrooms({ session, revision }: { session: LoginSession; revision: number }) {
  const { data, page, setPage, loading, busy, error, withdraw, refresh } = useMyClassrooms(
    session,
    revision,
  );
  return (
    <section className="border-line bg-paper rounded-xl border p-6">
      <h1 className="text-2xl font-bold">Lớp học của tôi</h1>
      {loading ? (
        <p role="status">Đang tải lớp học…</p>
      ) : error ? (
        <p role="alert">{error}</p>
      ) : !data?.items.length ? (
        <p className="text-muted mt-3">
          Chưa có lớp học trong trang này. Bạn có thể nhập mã để tham gia lớp.
        </p>
      ) : (
        <ul className="mt-4 space-y-4">
          {data.items.map((item) => (
            <li className="border-line rounded-md border p-3" key={item.id}>
              <h2 className="font-semibold">{item.classroomName}</h2>
              <p>
                {item.subject} ·{" "}
                {item.classroomStatus === "ARCHIVED"
                  ? "Lớp đã lưu trữ"
                  : item.status === "ACTIVE"
                    ? "Đang tham gia"
                    : item.status === "REMOVED"
                      ? "Đã được gỡ khỏi lớp"
                      : "Đã rời lớp"}
              </p>
              <p className="text-muted text-sm">
                Tham gia lần đầu lúc{" "}
                {new Date(item.joinedAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}
              </p>
              {item.status === "ACTIVE" && item.statusChangedAt && (
                <p className="text-muted text-sm">
                  Quay lại lúc{" "}
                  {new Date(item.statusChangedAt).toLocaleString("vi-VN", {
                    timeZone: "Asia/Ho_Chi_Minh",
                  })}
                </p>
              )}
              {item.status === "ACTIVE" && (
                <button
                  className="text-brand mt-2"
                  type="button"
                  disabled={Boolean(busy)}
                  onClick={() => void withdraw(item.id)}
                >
                  Rời lớp
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
      <div className="mt-4 flex gap-3">
        <button
          className="text-brand disabled:opacity-50"
          disabled={loading || page === 0}
          onClick={() => setPage((v) => v - 1)}
          type="button"
        >
          Trang trước
        </button>
        <span>Trang {page + 1}</span>
        <button
          className="text-brand disabled:opacity-50"
          disabled={loading || !data?.hasNext}
          onClick={() => setPage((v) => v + 1)}
          type="button"
        >
          Trang sau
        </button>
        <button className="text-brand" onClick={refresh} disabled={loading} type="button">
          Làm mới
        </button>
      </div>
    </section>
  );
}
