import { useEffect, useRef, useState } from "react";
import { AnimatePresence } from "framer-motion";
import type { LoginSession } from "@teachmate/auth";
import { ConfirmDialog } from "@teachmate/ui";
import type { MyEnrollment } from "./api";
import { useMyClassrooms } from "./useMyClassrooms";
export function MyClassrooms({
  session,
  revision,
  highlightClassroomId = "",
}: {
  session: LoginSession;
  revision: number;
  highlightClassroomId?: string;
}) {
  const { data, page, setPage, loading, busy, error, withdraw, refresh } = useMyClassrooms(
    session,
    revision,
  );
  const [leaving, setLeaving] = useState<MyEnrollment | null>(null);
  const section = useRef<HTMLElement>(null);
  useEffect(() => {
    if (loading || !highlightClassroomId) return;
    const row = section.current?.querySelector<HTMLElement>("[data-highlighted='true']");
    row?.focus({ preventScroll: true });
    row?.scrollIntoView?.({
      behavior: window.matchMedia?.("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth",
      block: "nearest",
    });
  }, [loading, data, highlightClassroomId]);
  const active = data?.items.filter((item) => item.status === "ACTIVE") ?? [];
  const inactive = data?.items.filter((item) => item.status !== "ACTIVE") ?? [];
  function rows(items: MyEnrollment[]) {
    return (
      <ul className="mt-4 space-y-3">
        {items.map((item) => (
          <li
            key={item.id}
            tabIndex={-1}
            data-highlighted={item.classroomId === highlightClassroomId}
            className={`border-line rounded-lg border p-4 ${item.classroomId === highlightClassroomId ? "bg-brand-soft ring-brand ring-2" : ""}`}
          >
            <h3 className="font-semibold">{item.classroomName}</h3>
            <p className="text-muted text-sm">
              {item.subject} ·{" "}
              {item.classroomStatus === "ARCHIVED"
                ? "Lớp đã lưu trữ"
                : item.status === "ACTIVE"
                  ? "Đang tham gia"
                  : item.status === "REMOVED"
                    ? "Đã được gỡ khỏi lớp"
                    : "Đã rời lớp"}
            </p>
            <p className="text-muted mt-2 text-sm">Tham gia lần đầu lúc {date(item.joinedAt)}</p>
            {item.status === "ACTIVE" && item.statusChangedAt && (
              <p className="text-muted text-sm">Quay lại lúc {date(item.statusChangedAt)}</p>
            )}
            {item.status === "ACTIVE" && (
              <button
                className="action-link text-danger mt-3 text-sm"
                type="button"
                disabled={Boolean(busy)}
                onClick={() => setLeaving(item)}
              >
                Rời lớp
              </button>
            )}
          </li>
        ))}
      </ul>
    );
  }
  return (
    <section
      ref={section}
      className="border-line bg-paper rounded-xl border p-5 sm:p-6"
      aria-labelledby="my-classrooms-title"
    >
      <div className="flex items-center justify-between gap-3">
        <h2 id="my-classrooms-title" className="text-xl font-bold">
          Lớp học của tôi
        </h2>
        <button
          className="action-link text-brand text-sm"
          onClick={refresh}
          disabled={loading}
          type="button"
        >
          Làm mới
        </button>
      </div>
      {loading ? (
        <p className="text-muted mt-4" role="status">
          Đang tải lớp học…
        </p>
      ) : error ? (
        <p className="bg-danger-soft text-danger mt-4 rounded-md p-3" role="alert">
          {error}
        </p>
      ) : !data?.totalItems ? (
        <p className="text-muted mt-3">
          Bạn chưa tham gia lớp nào. Nhập mã giáo viên chia sẻ để bắt đầu.
        </p>
      ) : (
        <>
          {active.length ? (
            rows(active)
          ) : (
            <p className="text-muted mt-4">Không có lớp đang học trên trang này.</p>
          )}
          {inactive.length > 0 && (
            <details className="border-line mt-5 border-t pt-4">
              <summary className="text-muted hover:text-ink cursor-pointer rounded-md font-semibold">
                Lớp đã rời / đã được gỡ ({inactive.length})
              </summary>
              {rows(inactive)}
            </details>
          )}
        </>
      )}
      {data && data.totalPages > 1 && (
        <nav className="mt-5 flex items-center gap-3" aria-label="Phân trang lớp học">
          <button
            className="action-link text-brand"
            disabled={loading || page === 0}
            onClick={() => setPage((v) => v - 1)}
            type="button"
          >
            Trang trước
          </button>
          <span>
            Trang {page + 1}/{data.totalPages}
          </span>
          <button
            className="action-link text-brand"
            disabled={loading || !data.hasNext}
            onClick={() => setPage((v) => v + 1)}
            type="button"
          >
            Trang sau
          </button>
        </nav>
      )}
      <AnimatePresence>
        {leaving && (
          <ConfirmDialog
            title={`Rời lớp ${leaving.classroomName}?`}
            description="Bạn có thể tham gia lại bằng mã còn hiệu lực nếu lớp còn chỗ."
            confirmLabel="Rời lớp"
            warning
            busy={Boolean(busy)}
            onCancel={() => setLeaving(null)}
            onConfirm={() => void withdraw(leaving.id).then(() => setLeaving(null))}
          />
        )}
      </AnimatePresence>
    </section>
  );
}
function date(value: string) {
  return new Date(value).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" });
}
