import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { previewClassroom, joinClassroom, type JoinPreview, type Enrollment } from "./api";
import { pendingJoinCodeKey } from "./invitation";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useStudentEnrollment(session: LoginSession | null, onJoined: () => void) {
  const tenantId = session?.user.memberships.find((item) =>
    item.roles.includes("STUDENT"),
  )?.workspaceId;
  const [code, setCode] = useState(
    () =>
      new URLSearchParams(window.location.search).get("code") ??
      window.sessionStorage.getItem(pendingJoinCodeKey) ??
      "",
  );
  useEffect(() => {
    window.sessionStorage.removeItem(pendingJoinCodeKey);
  }, []);
  const [preview, setPreview] = useState<JoinPreview | null>(null);
  const [enrollment, setEnrollment] = useState<Enrollment | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit() {
    if (!session || !tenantId) return;
    setBusy(true);
    setError("");
    setEnrollment(null);
    try {
      setPreview(await previewClassroom(baseUrl, session, tenantId, code.trim().toUpperCase()));
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusy(false);
    }
  }
  async function confirm() {
    if (!session || !tenantId || !preview) return;
    setBusy(true);
    setError("");
    try {
      setEnrollment(
        await joinClassroom(
          baseUrl,
          session,
          tenantId,
          code.trim().toUpperCase(),
          preview.classroomId,
        ),
      );
      setPreview(null);
      onJoined();
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusy(false);
    }
  }
  function changeCode(value: string) {
    setCode(value);
    setPreview(null);
    setEnrollment(null);
    setError("");
  }
  return { tenantId, code, changeCode, preview, enrollment, busy, error, submit, confirm };
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể tham gia lớp. Vui lòng thử lại.";
}
