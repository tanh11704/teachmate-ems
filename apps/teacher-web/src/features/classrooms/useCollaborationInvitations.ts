import { useCallback, useEffect, useRef, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  acceptCollaborationInvitation,
  declineCollaborationInvitation,
  listCollaborationInvitations,
  type CollaborationInvitation,
} from "./api";
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export const INVITATION_PAGE_SIZE = 20;
const LOAD_ERROR = "Không thể tải lời mời cộng tác. Vui lòng thử lại.";

function errorMessage(reason: unknown, fallback: string) {
  return reason instanceof Error && reason.message ? reason.message : fallback;
}

export function useCollaborationInvitations(
  session: LoginSession,
  tenantId: string,
  onAccepted?: (invitation: CollaborationInvitation) => void,
) {
  const [items, setItems] = useState<CollaborationInvitation[]>([]);
  const [total, setTotal] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState<{ id: string; action: "accept" | "decline" } | null>(null);
  // Bumped on every (re)load and on unmount so stale responses are ignored.
  const generation = useRef(0);

  const reload = useCallback(() => {
    const current = ++generation.current;
    setLoading(true);
    setLoadError("");
    void listCollaborationInvitations(apiBaseUrl, session, tenantId, 0, INVITATION_PAGE_SIZE)
      .then((page) => {
        if (generation.current !== current) return;
        setItems(page.items);
        setTotal(page.totalItems);
        setHasMore(page.hasNext);
      })
      .catch((reason: unknown) => {
        // The inbox is supplementary: a failed load must not block the class list,
        // but the teacher must be told so they can retry.
        if (generation.current !== current) return;
        setItems([]);
        setTotal(0);
        setHasMore(false);
        setLoadError(errorMessage(reason, LOAD_ERROR));
      })
      .finally(() => {
        if (generation.current === current) setLoading(false);
      });
  }, [session, tenantId]);

  useEffect(() => {
    reload();
    return () => {
      generation.current += 1;
    };
  }, [reload]);

  async function loadMore() {
    if (loading || loadingMore || !hasMore) return;
    const current = generation.current;
    setLoadingMore(true);
    setLoadError("");
    try {
      // Accepting or declining removes rows server-side, shifting later rows forward.
      // Requesting the page that contains our next unseen offset (and de-duplicating)
      // avoids skipping invitations that moved onto an earlier page.
      const page = await listCollaborationInvitations(
        apiBaseUrl,
        session,
        tenantId,
        Math.floor(items.length / INVITATION_PAGE_SIZE),
        INVITATION_PAGE_SIZE,
      );
      if (generation.current !== current) return;
      setItems((existing) => {
        const seen = new Set(existing.map((item) => item.id));
        return [...existing, ...page.items.filter((item) => !seen.has(item.id))];
      });
      setTotal(page.totalItems);
      setHasMore(page.hasNext);
    } catch (reason) {
      if (generation.current === current) setLoadError(errorMessage(reason, LOAD_ERROR));
    } finally {
      if (generation.current === current) setLoadingMore(false);
    }
  }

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
      const remaining = items.filter((item) => item.id !== invitation.id);
      setItems(remaining);
      setTotal((current) => Math.max(0, current - 1));
      // Responding to the last loaded row would otherwise hide later pages entirely.
      if (!remaining.length && hasMore) reload();
      if (action === "accept") onAccepted?.(invitation);
      return true;
    } catch (reason) {
      setError(errorMessage(reason, "Không thể phản hồi lời mời. Vui lòng thử lại."));
      return false;
    } finally {
      setBusy(null);
    }
  }

  return {
    items,
    total,
    hasMore,
    loading,
    loadingMore,
    loadError,
    error,
    busy,
    reload,
    loadMore,
    accept: (invitation: CollaborationInvitation) => respond(invitation, "accept"),
    decline: (invitation: CollaborationInvitation) => respond(invitation, "decline"),
  };
}
