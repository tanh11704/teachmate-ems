import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { listClassroomEnrollments, type ClassroomStudent } from "./api";
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useClassroomRoster(session: LoginSession, tenantId: string, classroomId: string) {
  const [students, setStudents] = useState<ClassroomStudent[]>([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [refresh, setRefresh] = useState(0);
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    setStudents([]);
    void listClassroomEnrollments(apiBaseUrl, session, tenantId, classroomId)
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
  return { students, error, loading, refresh: () => setRefresh((value) => value + 1) };
}
