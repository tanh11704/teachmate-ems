import { useEffect, useRef, useState } from "react";
import type { AuthContextValue } from "./AuthContext";
import {
  exchangeAuthorizationCode,
  requestGoogleSession,
  requestSession,
  hasPortalAccess,
  availablePortals,
  portalName,
  refreshSession,
  requestLogout,
  type AuthMode,
  type LoginSession,
  type Workspace,
} from "./index";

export type AuthSessionOptions = {
  baseUrl: string;
  workspace: Workspace;
  googleClientId?: string;
  enforcePortalAccess?: boolean;
};

export function useAuthSessionController({
  baseUrl,
  workspace,
  googleClientId,
  enforcePortalAccess = true,
}: AuthSessionOptions): { auth: AuthContextValue; initializing: boolean } {
  const [session, setSession] = useState<LoginSession | null>(null);
  const sessionVersion = useRef(0);
  const [initializing, setInitializing] = useState(true);

  useEffect(() => {
    const isAuthorizationCallback =
      window.location.pathname.endsWith("/auth/callback") &&
      new URLSearchParams(window.location.search).has("code");
    clearLocalSessions(false);
    if (isAuthorizationCallback) {
      setInitializing(false);
      return;
    }
    let active = true;
    const version = sessionVersion.current;
    void refreshSession(baseUrl)
      .then((next) => {
        if (!active || version !== sessionVersion.current) return;
        if (enforcePortalAccess) ensurePortalAccess(next, workspace);
        setSession(next);
      })
      .catch(() => {
        if (active && version === sessionVersion.current) setSession(null);
      })
      .finally(() => {
        if (active) setInitializing(false);
      });
    return () => {
      active = false;
    };
    // Refresh once when this provider is mounted; scheduled rotation is handled below.
  }, [baseUrl, enforcePortalAccess, workspace]);

  useEffect(() => {
    if (!session) return;
    const version = sessionVersion.current;
    let active = true;
    const applyRefreshedSession = (next: LoginSession) => {
      if (!active || version !== sessionVersion.current) return;
      if (enforcePortalAccess) ensurePortalAccess(next, workspace);
      setSession(next);
    };
    const expireSession = () => {
      if (active && version === sessionVersion.current) setSession(null);
    };
    const remaining = Date.parse(session.expiresAt) - Date.now() - 30_000;
    if (remaining <= 0) {
      void refreshSession(baseUrl).then(applyRefreshedSession).catch(expireSession);
      return () => {
        active = false;
      };
    }
    const timeout = window.setTimeout(
      () => void refreshSession(baseUrl).then(applyRefreshedSession).catch(expireSession),
      remaining,
    );
    return () => {
      active = false;
      window.clearTimeout(timeout);
    };
  }, [baseUrl, enforcePortalAccess, session, workspace]);

  async function authenticate(mode: AuthMode, email: string, password: string) {
    const next = await requestSession(baseUrl, mode, { email, password, workspace });
    if (enforcePortalAccess) ensurePortalAccess(next, workspace);
    setSession(next);
  }

  async function authenticateWithGoogle(credential: string) {
    const next = await requestGoogleSession(baseUrl, credential, workspace);
    if (enforcePortalAccess) ensurePortalAccess(next, workspace);
    setSession(next);
  }

  async function completeAuthorization(code: string, redirectUri: string) {
    const next = await exchangeAuthorizationCode(baseUrl, code, redirectUri);
    ensurePortalAccess(next, workspace);
    setSession(next);
  }

  return {
    initializing,
    auth: {
      session,
      authenticate,
      authenticateWithGoogle,
      completeAuthorization,
      googleClientId,
      reloadSession: async () => {
        const version = sessionVersion.current;
        const next = await refreshSession(baseUrl);
        if (version !== sessionVersion.current) return;
        if (enforcePortalAccess) ensurePortalAccess(next, workspace);
        setSession(next);
      },
      logout: async () => {
        sessionVersion.current += 1;
        setSession(null);
        try {
          await requestLogout(baseUrl);
        } finally {
          clearLocalSessions();
          setSession(null);
        }
      },
    },
  };
}

function clearLocalSessions(includeWorkspace = true) {
  if (typeof window === "undefined") return;
  Object.keys(window.sessionStorage)
    .filter(
      (key) =>
        key.startsWith("teachmate.auth.") ||
        (includeWorkspace && key.startsWith("teachmate.active-workspace.")),
    )
    .forEach((key) => window.sessionStorage.removeItem(key));
}

function ensurePortalAccess(session: LoginSession, requested: Workspace) {
  if (hasPortalAccess(session, requested)) return;
  const available = availablePortals(session)[0];
  if (!available)
    throw new Error("Tài khoản chưa được cấp quyền truy cập không gian ExamTwin nào.");
  throw new Error(
    `Tài khoản của bạn thuộc ${portalName(available)}. Vui lòng tiếp tục tại đúng cổng.`,
  );
}
