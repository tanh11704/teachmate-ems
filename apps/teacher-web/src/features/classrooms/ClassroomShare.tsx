import { useState } from "react";
import type { Classroom } from "./api";
import { useExpiredAt } from "./useExpiredAt";
const studentWebUrl = import.meta.env.VITE_STUDENT_WEB_URL ?? "http://localhost:5174";
export function ClassroomShare({ classroom }: { classroom: Classroom }) {
  const expired = useExpiredAt(classroom.joinCodeExpiresAt);
  const archived = classroom.status === "ARCHIVED";
  const full =
    classroom.capacity != null && (classroom.activeEnrollmentCount ?? 0) >= classroom.capacity;
  const stopped = expired || archived || full;
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  async function copy(link: boolean) {
    setMessage("");
    setError("");
    try {
      await navigator.clipboard.writeText(
        link
          ? `${studentWebUrl}/classrooms?code=${encodeURIComponent(classroom.joinCode)}`
          : classroom.joinCode,
      );
      setMessage(link ? "Đã sao chép liên kết" : "Đã sao chép mã");
    } catch {
      setError("Không thể sao chép. Bạn có thể chọn và sao chép mã bên dưới.");
    }
  }
  return (
    <div className="border-line mb-5 mt-4 border-t pt-4">
      {!stopped && <span className="text-success text-xs font-semibold">Đang nhận học sinh</span>}
      {stopped && (
        <span className="bg-danger-soft text-danger inline-block rounded-full px-3 py-1 text-xs font-semibold">
          {archived ? "Đã lưu trữ" : expired ? "Đang dừng nhận" : "Đã đủ sĩ số"}
        </span>
      )}
      <p
        className={`mt-2 font-mono text-lg font-bold tracking-[.18em] ${stopped ? "text-muted" : "text-ink"}`}
        aria-label="Mã tham gia"
      >
        {classroom.joinCode}
      </p>
      {!stopped ? (
        <div className="mt-3 flex flex-wrap gap-3">
          <button
            type="button"
            className="action-link text-brand text-sm"
            onClick={() => void copy(false)}
          >
            Sao chép mã
          </button>
          <button
            type="button"
            className="action-link text-brand text-sm"
            onClick={() => void copy(true)}
          >
            Sao chép liên kết
          </button>
        </div>
      ) : (
        <p className="text-muted mt-2 text-sm">
          {!archived && !expired
            ? "Lớp đã đủ sĩ số. Tăng sĩ số tối đa trong tab “Tham gia lớp” để nhận thêm học sinh."
            : "Mã hiện không nhận học sinh. Mở tab “Tham gia lớp” để xem điều kiện."}
        </p>
      )}
      {message && (
        <p role="status" className="text-success mt-2 text-sm">
          {message}
        </p>
      )}
      {error && (
        <p role="alert" className="bg-danger-soft text-danger mt-2 rounded-md p-2 text-sm">
          {error}
        </p>
      )}
    </div>
  );
}
export function EnrollmentCount({ classroom }: { classroom: Classroom }) {
  return (
    <p className="text-muted mt-3 text-sm">
      Đang học:{" "}
      <strong className="text-ink">
        {classroom.activeEnrollmentCount ?? "—"}/{classroom.capacity ?? "không giới hạn"}
      </strong>
    </p>
  );
}
