import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";
type Student = { id: string; studentEmail: string; status: string; joinedAt: string };
export function Roster({
  session,
  tenantId,
  classroomId,
}: {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
}) {
  const [students, setStudents] = useState<Student[]>([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [refresh, setRefresh] = useState(0);
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    setStudents([]);
    void requestApi<Student[]>(
      import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
      `/api/v1/classrooms/${classroomId}/enrollments`,
      { headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId } },
    )
      .then((items) => {
        if (active) setStudents(items);
      })
      .catch((reason: unknown) => {
        if (active)
          setError(reason instanceof Error ? reason.message : "Không thể tải danh sách học sinh.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenantId, classroomId, refresh]);
  return (
    <details className="border-line mt-4 border-t pt-4">
      <summary className="cursor-pointer font-semibold">Danh sách học sinh</summary>
      <button
        className="text-brand mt-3"
        type="button"
        disabled={loading}
        onClick={() => setRefresh((value) => value + 1)}
      >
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
