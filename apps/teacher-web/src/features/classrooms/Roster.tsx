import type { LoginSession } from "@teachmate/auth";
import { useClassroomRoster } from "./useClassroomRoster";
export function Roster({
  session,
  tenantId,
  classroomId,
}: {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
}) {
  const { students, error, loading, refresh } = useClassroomRoster(session, tenantId, classroomId);
  return (
    <details className="border-line mt-4 border-t pt-4">
      <summary className="cursor-pointer font-semibold">Danh sách học sinh</summary>
      <button className="text-brand mt-3" type="button" disabled={loading} onClick={refresh}>
        Làm mới
      </button>
      {loading ? (
        <p role="status">Đang tải học sinh…</p>
      ) : error ? (
        <p role="alert">{error}</p>
      ) : students.length === 0 ? (
        <p className="text-muted mt-2">Chưa có học sinh tham gia.</p>
      ) : (
        <ul className="mt-3 space-y-2">
          {students.map((student) => (
            <li className="break-words text-sm" key={student.id}>
              {student.studentEmail} · Đang tham gia ·{" "}
              {new Date(student.joinedAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}
            </li>
          ))}
        </ul>
      )}
    </details>
  );
}
