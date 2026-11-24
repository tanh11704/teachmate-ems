import { useCallback, useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { hasPermission } from "@teachmate/auth/react";
import { ApiError } from "@teachmate/api-client";
import { getEntitlement, type Entitlement, type FeatureCode, type QuotaCode } from "./api";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

type State = {
  key: string;
  entitlement: Entitlement | null;
  loading: boolean;
  error: string;
  forbidden: boolean;
};

/**
 * Loads the active workspace's plan and usage. The server stays authoritative: unknown or
 * loading state never blocks an action in the UI. Re-keys on workspace so a switch drops data.
 */
export function useEntitlement(session: LoginSession | null | undefined, workspaceId?: string) {
  const canRead = Boolean(
    session?.user?.memberships &&
    workspaceId &&
    hasPermission(session, "SUBSCRIPTION_READ", workspaceId),
  );
  const key = canRead ? `${session!.user.id}:${workspaceId}` : "";
  const [state, setState] = useState<State>(() => initial(key, canRead));
  const [revision, setRevision] = useState(0);
  const current = state.key === key ? state : initial(key, canRead);

  useEffect(() => {
    if (!canRead || !session || !workspaceId) return;
    let active = true;
    setState((previous) => ({
      key,
      entitlement: previous.key === key ? previous.entitlement : null,
      loading: true,
      error: "",
      forbidden: false,
    }));
    void getEntitlement(apiBaseUrl, session, workspaceId)
      .then((entitlement) => {
        if (active) setState({ key, entitlement, loading: false, error: "", forbidden: false });
      })
      .catch((reason: unknown) => {
        if (!active) return;
        const forbidden = reason instanceof ApiError && reason.status === 403;
        setState({
          key,
          entitlement: null,
          loading: false,
          forbidden,
          error: forbidden
            ? "Bạn không có quyền xem gói và hạn mức của không gian làm việc này."
            : reason instanceof Error
              ? reason.message
              : "Không thể tải gói và hạn mức. Vui lòng thử lại.",
        });
      });
    return () => {
      active = false;
    };
  }, [canRead, key, session, workspaceId, revision]);

  const reload = useCallback(() => setRevision((value) => value + 1), []);
  const entitlement = current.entitlement;
  const quotaFor = useCallback(
    (code: QuotaCode) => entitlement?.quotas.find((quota) => quota.code === code),
    [entitlement],
  );
  const isFeatureGranted = useCallback(
    (code: FeatureCode) =>
      entitlement?.features.find((feature) => feature.code === code)?.granted ?? true,
    [entitlement],
  );

  return {
    canRead,
    entitlement,
    loading: current.loading,
    error: current.error,
    forbidden: current.forbidden || (!canRead && Boolean(session && workspaceId)),
    reload,
    quotaFor,
    isFeatureGranted,
  };
}

function initial(key: string, canRead: boolean): State {
  return { key, entitlement: null, loading: canRead, error: "", forbidden: false };
}
