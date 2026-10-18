import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { myEnrollments, withdrawEnrollment, type MyEnrollmentPage } from "./api";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useMyClassrooms(session: LoginSession, revision: number) {
  const tenantId = session.user.memberships.find((item) =>
    item.roles.includes("STUDENT"),
  )?.workspaceId;
  const [data, setData] = useState<MyEnrollmentPage | null>(null);
  const [page, setPage] = useState(0);
  const [refresh, setRefresh] = useState(0);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  useEffect(() => {
    let active = true;
    setData(null);
    setError("");
    setLoading(true);
    if (!tenantId) {
      setLoading(false);
      return;
    }
    void myEnrollments(baseUrl, session, tenantId, page)
      .then((value) => {
        if (active) setData(value);
      })
      .catch((reason: unknown) => {
        if (active) setError(reason instanceof Error ? reason.message : "Không thể tải lớp học.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenantId, page, refresh, revision]);
  async function withdraw(id: string) {
    if (
      !tenantId ||
      !window.confirm("Rời lớp học? Bạn có thể tham gia lại bằng mã còn hiệu lực nếu lớp còn chỗ.")
    )
      return;
    setBusy(id);
    setError("");
    try {
      await withdrawEnrollment(baseUrl, session, tenantId, id);
      setRefresh((v) => v + 1);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể rời lớp.");
    } finally {
      setBusy("");
    }
  }
  return {
    data,
    page,
    setPage,
    loading,
    busy,
    error,
    withdraw,
    refresh: () => setRefresh((v) => v + 1),
  };
}
