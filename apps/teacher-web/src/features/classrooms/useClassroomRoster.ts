import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { removeStudent, listClassroomEnrollments, type ClassroomRosterPage } from "./api";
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
  async function remove(enrollmentId: string) {
    if (!window.confirm("Gỡ học sinh khỏi lớp? Học sinh sẽ không thể dùng mã để tự tham gia lại."))
      return;
    setRemoving(enrollmentId);
    setError("");
    try {
      await removeStudent(apiBaseUrl, session, tenantId, classroomId, enrollmentId);
      setRefresh((value) => value + 1);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể gỡ học sinh.");
    } finally {
      setRemoving("");
    }
  }
  return {
    removing,
    remove,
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
