import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  acceptCollaborationInvitation,
  declineCollaborationInvitation,
  listCollaborationInvitations,
  type CollaborationInvitation,
} from "./api";
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useCollaborationInvitations(
  session: LoginSession,
  tenantId: string,
  onAccepted?: (invitation: CollaborationInvitation) => void,
) {
  const [items, setItems] = useState<CollaborationInvitation[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState<{ id: string; action: "accept" | "decline" } | null>(null);
  useEffect(() => {
    let active = true;
    setLoading(true);
    void listCollaborationInvitations(apiBaseUrl, session, tenantId)
      .then((page) => {
        if (active) setItems(page.items);
      })
      .catch(() => {
        // The inbox is supplementary: a failed load must not block the class list.
        if (active) setItems([]);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenantId]);

  async function respond(invitation: CollaborationInvitation, action: "accept" | "decline") {
    setBusy({ id: invitation.id, action });
    setError("");
    try {
      await (action === "accept" ? acceptCollaborationInvitation : declineCollaborationInvitation)(
        apiBaseUrl,
        session,
        tenantId,
        invitation.id,
      );
      setItems((current) => current.filter((item) => item.id !== invitation.id));
      if (action === "accept") onAccepted?.(invitation);
      return true;
    } catch (reason) {
      setError(
        reason instanceof Error && reason.message
          ? reason.message
          : "Không thể phản hồi lời mời. Vui lòng thử lại.",
      );
      return false;
    } finally {
      setBusy(null);
    }
  }

  return {
    items,
    loading,
    error,
    busy,
    accept: (invitation: CollaborationInvitation) => respond(invitation, "accept"),
    decline: (invitation: CollaborationInvitation) => respond(invitation, "decline"),
  };
}
