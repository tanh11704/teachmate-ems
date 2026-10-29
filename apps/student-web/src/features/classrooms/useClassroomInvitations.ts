import { useEffect, useRef, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  myInvitations,
  acceptClassroomInvitation,
  type ClassroomInvitation,
  type ClassroomInvitationPage,
} from "./api";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useClassroomInvitations(
  session: LoginSession,
  onAccepted: (classroomId: string) => void,
) {
  const tenantId = session.user.memberships.find((item) =>
    item.roles.includes("STUDENT"),
  )?.workspaceId;
  const [data, setData] = useState<ClassroomInvitationPage | null>(null);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [announcement, setAnnouncement] = useState("");
  const [page, setPage] = useState(0);
  const [revision, setRevision] = useState(0);
  const guard = useRef(false);
  const accepting = useRef<AbortController | null>(null);
  useEffect(() => () => accepting.current?.abort(), [session.user.id, tenantId]);
  useEffect(() => {
    if (!tenantId) return;
    const controller = new AbortController();
    setLoading(true);
    setData(null);
    setError("");
    void myInvitations(baseUrl, session, tenantId, page, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setData(result);
      })
      .catch((reason: unknown) => {
        if (!controller.signal.aborted) setError(message(reason));
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [session, tenantId, page, revision]);
  async function accept(invitation: ClassroomInvitation) {
    if (!tenantId || guard.current) return false;
    guard.current = true;
    setBusy(true);
    setError("");
    const controller = new AbortController();
    accepting.current = controller;
    try {
      await acceptClassroomInvitation(baseUrl, session, tenantId, invitation.id, controller.signal);
      if (controller.signal.aborted) return false;
      setAnnouncement(`Bạn đã tham gia lớp ${invitation.classroomName}.`);
      setRevision((value) => value + 1);
      onAccepted(invitation.classroomId);
      return true;
    } catch (reason) {
      if (!controller.signal.aborted) setError(message(reason));
      return false;
    } finally {
      guard.current = false;
      if (!controller.signal.aborted) setBusy(false);
    }
  }
  return {
    tenantId,
    data,
    loading,
    busy,
    error,
    announcement,
    page,
    setPage,
    accept,
    reload: () => setRevision((value) => value + 1),
  };
}
function message(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể xử lý lời mời vào lớp.";
}
