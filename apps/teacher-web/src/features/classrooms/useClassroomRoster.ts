import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  removeStudent,
  restoreStudent,
  listClassroomEnrollments,
  type ClassroomRosterPage,
  type ClassroomStudent,
} from "./api";
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useClassroomRoster(session: LoginSession, tenantId: string, classroomId: string) {
  const [data, setData] = useState<ClassroomRosterPage | null>(null);
  const [removing, setRemoving] = useState("");
  const [page, setPage] = useState(0);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [refresh, setRefresh] = useState(0);
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    setData(null);
    void listClassroomEnrollments(apiBaseUrl, session, tenantId, classroomId, page)
      .then((items) => {
        if (active) setData(items);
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
  }, [session, tenantId, classroomId, page, refresh]);
  async function changeStatus(student: ClassroomStudent, restore = false) {
    const label = [
      student.studentDisplayName || "học sinh chưa cập nhật tên",
      student.studentEmail || student.studentMaskedEmail,
    ]
      .filter(Boolean)
      .join(" · ");
    if (
      !window.confirm(
        restore
          ? `Khôi phục ${label} vào lớp?`
          : `Gỡ ${label} khỏi lớp? Học sinh chỉ quay lại khi giáo viên khôi phục.`,
      )
    )
      return;
    setRemoving(student.id);
    setError("");
    try {
      await (restore ? restoreStudent : removeStudent)(
        apiBaseUrl,
        session,
        tenantId,
        classroomId,
        student.id,
      );
      setRefresh((value) => value + 1);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể cập nhật học sinh.");
    } finally {
      setRemoving("");
    }
  }
  return {
    removing,
    remove: (student: ClassroomStudent) => changeStatus(student),
    restore: (student: ClassroomStudent) => changeStatus(student, true),
    data,
    page,
    error,
    loading,
    nextPage: () => setPage((value) => value + 1),
    previousPage: () => setPage((value) => Math.max(0, value - 1)),
    refresh: () => {
      setPage(0);
      setRefresh((value) => value + 1);
    },
  };
}
