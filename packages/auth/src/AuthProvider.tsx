import { useEffect, useState, type ReactNode } from "react";
import { AuthContext } from "./AuthContext";
import {
  exchangeAuthorizationCode,
  requestGoogleSession,
  requestSession,
  hasPortalAccess,
  availablePortals,
  portalName,
  type AuthMode,
  type LoginSession,
  type Workspace,
} from "./index";

function restoreSession(
  key: string,
  workspace: Workspace,
  enforcePortalAccess: boolean,
): LoginSession | null {
  if (typeof window === "undefined") return null;
  try {
    const value = window.sessionStorage.getItem(key);
    if (!value) return null;
    const session = JSON.parse(value) as LoginSession;
    if (
      !session.accessToken ||
      (enforcePortalAccess && !hasPortalAccess(session, workspace)) ||
      Date.parse(session.expiresAt) <= Date.now()
    ) {
      window.sessionStorage.removeItem(key);
      return null;
    }
    return session;
  } catch {
    window.sessionStorage.removeItem(key);
    return null;
  }
}

export function AuthProvider({
  baseUrl,
  workspace,
  googleClientId,
  enforcePortalAccess = true,
  children,
}: {
  baseUrl: string;
  workspace: Workspace;
  googleClientId?: string;
  enforcePortalAccess?: boolean;
  children: ReactNode;
}) {
  const storageKey = enforcePortalAccess
    ? `teachmate.auth.${workspace.toLowerCase()}`
    : "teachmate.auth.identity";
  const [session, setSession] = useState<LoginSession | null>(() =>
    restoreSession(storageKey, workspace, enforcePortalAccess),
  );

  useEffect(() => {
    if (!session) {
      window.sessionStorage.removeItem(storageKey);
      return;
    }
    window.sessionStorage.setItem(storageKey, JSON.stringify(session));
    const remaining = Date.parse(session.expiresAt) - Date.now();
    if (remaining <= 0) {
      setSession(null);
      return;
    }
    const timeout = window.setTimeout(() => setSession(null), remaining);
    return () => window.clearTimeout(timeout);
  }, [session, storageKey]);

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

  return (
    <AuthContext.Provider
      value={{
        session,
        authenticate,
        authenticateWithGoogle,
        completeAuthorization,
        googleClientId,
        logout: () => setSession(null),
      }}
    >
      {children}
    </AuthContext.Provider>
  );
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
